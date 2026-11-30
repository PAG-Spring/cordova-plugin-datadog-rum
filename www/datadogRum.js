
/* Datadog facade for OutSystems.
 *
 * Native configuration comes from LifeTime Extensibility Configuration.
 * Browser RUM uses the configuration retrieved from the native plugin.
 *
 * All methods are defensive and must not interrupt OutSystems.
 */

var exec = require('cordova/exec');
var SERVICE = 'DatadogRum';

var SITE_MAP = {
    US1: 'datadoghq.com',
    US3: 'us3.datadoghq.com',
    US5: 'us5.datadoghq.com',
    EU1: 'datadoghq.eu',
    AP1: 'ap1.datadoghq.com'
};

var initPromise = null;
var initialized = false;

var blockTimers = {};


/* ---------- helpers ---------- */

function native(action, args) {
    return new Promise(function (resolve, reject) {
        try {
            exec(resolve, reject, SERVICE, action, args || []);
        } catch (e) {
            reject(e);
        }
    });
}

function rum() {
    return window.DD_RUM;
}

function safe(fn) {
    try {
        return fn();
    } catch (e) {
        return undefined;
    }
}

function validRate(value, fallback) {
    var rate = Number(value);

    return isFinite(rate) && rate >= 0 && rate <= 100
        ? rate
        : fallback;
}


/* ---------- facade ---------- */

var DatadogRum = {

    /* ---------- initialization ---------- */

    init: function (options) {

        if (initialized) {
            return Promise.resolve(true);
        }

        if (initPromise) {
            return initPromise;
        }

        options = options || {};

        initPromise = native('getConfig')
            .then(function (nc) {

                var sdk = rum();

                if (!sdk || typeof sdk.init !== 'function') {
                    return false;
                }

                if (!nc ||
                    nc.started !== true ||
                    !nc.applicationId ||
                    !nc.clientToken) {
                    return false;
                }

                var cfg = {
                    applicationId: nc.applicationId,
                    clientToken: nc.clientToken,
                    site: SITE_MAP[nc.site] || 'datadoghq.eu',
                    env: nc.env,
                    service: nc.service,

                    sessionSampleRate: validRate(
                        nc.sessionSampleRate, 100
                    ),

                    sessionReplaySampleRate: validRate(
                        nc.replaySampleRate, 20
                    ),

                    trackUserInteractions: true,
                    trackResources: true,
                    trackLongTasks: true,
                    defaultPrivacyLevel: 'mask'
                };

                /* Optional runtime configuration.
                 * Native credentials remain authoritative.
                 */

                var allowedOverrides = [
                    'version',
                    'defaultPrivacyLevel',
                    'allowedTracingUrls',
                    'trackUserInteractions',
                    'trackResources',
                    'trackLongTasks'
                ];

                allowedOverrides.forEach(function (key) {

                    if (options[key] !== undefined &&
                        options[key] !== null &&
                        options[key] !== '') {

                        cfg[key] = options[key];
                    }
                });

                sdk.init(cfg);

                initialized = true;

                return true;

            })
            .catch(function () {
                return false;
            })
            .then(function (result) {

                if (!result) {
                    initPromise = null;
                }

                return result;
            });

        return initPromise;
    },


    /* ---------- user / consent ---------- */

    setUser: function (user) {

        safe(function () {
            if (rum() && typeof rum().setUser === 'function') {
                rum().setUser(user);
            }
        });

        return native('setUser', [user])
            .catch(function () {});
    },


    clearUser: function () {

        safe(function () {
            if (rum() && typeof rum().clearUser === 'function') {
                rum().clearUser();
            }
        });

        return native('setUser', [{}])
            .catch(function () {});
    },


    setTrackingConsent: function (consent) {

        safe(function () {
            if (rum() &&
                typeof rum().setTrackingConsent === 'function') {

                rum().setTrackingConsent(consent);
            }
        });

        return native('setTrackingConsent', [consent])
            .catch(function () {});
    },


    /* ---------- screens ---------- */

    setViewName: function (name) {

        safe(function () {
            if (rum() && typeof rum().setViewName === 'function') {
                rum().setViewName(name);
            }
        });
    },


    /* ---------- blocks ---------- */

    startBlock: function (name) {

        safe(function () {
            blockTimers[name] = performance.now();
        });
    },


    endBlock: function (name, context) {

        safe(function () {

            var t0 = blockTimers[name];

            if (t0 === undefined) {
                return;
            }

            delete blockTimers[name];

            var ctx = Object.assign(
                {
                    block: name,
                    duration_ms: Math.round(
                        performance.now() - t0
                    )
                },
                context || {}
            );

            if (rum() && typeof rum().addAction === 'function') {
                rum().addAction(
                    'block_rendered:' + name,
                    ctx
                );
            }
        });
    },


    /* ---------- custom events ---------- */

    addAction: function (name, context) {

        safe(function () {
            if (rum() && typeof rum().addAction === 'function') {
                rum().addAction(name, context || {});
            }
        });
    },


    addTiming: function (name) {

        safe(function () {
            if (rum() && typeof rum().addTiming === 'function') {
                rum().addTiming(name);
            }
        });
    },


    addError: function (message, context) {

        safe(function () {
            if (rum() && typeof rum().addError === 'function') {
                rum().addError(
                    new Error(message),
                    context || {}
                );
            }
        });
    },


    setGlobalContextProperty: function (key, value) {

        safe(function () {
            if (rum() &&
                typeof rum().setGlobalContextProperty === 'function') {

                rum().setGlobalContextProperty(key, value);
            }
        });
    }

};

module.exports = DatadogRum;

