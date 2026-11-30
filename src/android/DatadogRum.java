
package com.company.datadog;

import android.app.Application;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.WebView;

import com.datadog.android.Datadog;
import com.datadog.android.DatadogSite;
import com.datadog.android.core.configuration.Configuration;
import com.datadog.android.privacy.TrackingConsent;
import com.datadog.android.rum.Rum;
import com.datadog.android.rum.RumConfiguration;
import com.datadog.android.sessionreplay.SessionReplay;
import com.datadog.android.sessionreplay.SessionReplayConfiguration;
import com.datadog.android.webview.WebViewTracking;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;


/**
 * Datadog bridge for OutSystems / Cordova.
 *
 * DESIGN
 *
 * - Native SDK initialization occurs in pluginInitialize(),
 *   before the first page loads.
 *
 * - Configuration is retrieved from Cordova preferences,
 *   populated through OutSystems LifeTime Extensibility Configuration.
 *
 * - Browser RUM retrieves the native configuration through getConfig().
 *
 * - WebViewTracking is enabled early to allow forwarding of
 *   Browser RUM events into the native Datadog session.
 *
 * - JavaScript-to-native calls are handled through execute().
 *
 * - Datadog failures must not interrupt the customer experience.
 *
 * - Tracking consent starts as PENDING and is subsequently
 *   controlled by the application.
 */

public class DatadogRum extends CordovaPlugin {

    private static final String TAG = "DatadogRum";
    private static final String NOT_SET = "NOT_SET";

    private boolean started = false;

    private final JSONObject publicConfig = new JSONObject();


    // ------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------

    @Override
    protected void pluginInitialize() {

        try {

            // ----------------------------------------------------
            // Read configuration
            // ----------------------------------------------------

            String applicationId =
                    pref("DD_APPLICATION_ID", NOT_SET);

            String clientToken =
                    pref("DD_CLIENT_TOKEN", NOT_SET);

            String env =
                    pref("DD_ENV", NOT_SET);

            String service =
                    pref("DD_SERVICE", NOT_SET);

            String site =
                    pref("DD_SITE", NOT_SET);


            // ----------------------------------------------------
            // Validate required configuration
            // ----------------------------------------------------

            if (isInvalid(applicationId)
                    || isInvalid(clientToken)
                    || isInvalid(env)
                    || isInvalid(service)
                    || isInvalid(site)) {

                Log.w(
                        TAG,
                        "Datadog configuration missing or invalid"
                );

                return;
            }


            // ----------------------------------------------------
            // Validate Datadog site
            // ----------------------------------------------------

            if (!isValidSite(site)) {

                Log.w(
                        TAG,
                        "Invalid Datadog site configuration"
                );

                return;
            }


            // ----------------------------------------------------
            // Read and validate sampling rates
            // ----------------------------------------------------

            float sessionRate = parseFloat(
                    pref("DD_SESSION_SAMPLE_RATE", "100"),
                    100f
            );

            float replayRate = parseFloat(
                    pref("DD_REPLAY_SAMPLE_RATE", "20"),
                    20f
            );


            // ----------------------------------------------------
            // Initialize native Datadog SDK
            // ----------------------------------------------------

            Application app =
                    cordova.getActivity().getApplication();

            Configuration configuration =
                    new Configuration.Builder(
                            clientToken,
                            env,
                            "",
                            service
                    )
                    .useSite(parseSite(site))
                    .build();

            // Consent must be explicitly granted by the app.
            Datadog.initialize(
                    app,
                    configuration,
                    TrackingConsent.PENDING
            );


            // ----------------------------------------------------
            // Enable native RUM
            // ----------------------------------------------------

            Rum.enable(
                    new RumConfiguration.Builder(applicationId)
                            .setSessionSampleRate(sessionRate)
                            .build()
            );


            // ----------------------------------------------------
            // Enable native Session Replay
            // ----------------------------------------------------

            SessionReplay.enable(
                    new SessionReplayConfiguration.Builder(
                            replayRate
                    ).build()
            );


            // ----------------------------------------------------
            // Enable WebView tracking
            // ----------------------------------------------------

            List<String> hosts = parseHosts(
                    pref("DD_WEBVIEW_HOSTS", "localhost")
            );

            enableWebViewTracking(hosts);


            // ----------------------------------------------------
            // Store configuration for Browser RUM
            // ----------------------------------------------------

            publicConfig.put(
                    "applicationId",
                    applicationId
            );

            publicConfig.put(
                    "clientToken",
                    clientToken
            );

            publicConfig.put(
                    "env",
                    env
            );

            publicConfig.put(
                    "service",
                    service
            );

            publicConfig.put(
                    "site",
                    site.toUpperCase(Locale.ROOT)
            );

            publicConfig.put(
                    "sessionSampleRate",
                    sessionRate
            );

            publicConfig.put(
                    "replaySampleRate",
                    replayRate
            );


            // ----------------------------------------------------
            // Initialization completed
            // ----------------------------------------------------

            started = true;

            Log.i(
                    TAG,
                    "Datadog native SDK started"
            );

        } catch (Exception e) {

            started = false;

            Log.e(
                    TAG,
                    "Datadog start failed",
                    e
            );
        }
    }


    // ------------------------------------------------------------
    // JavaScript to native
    // ------------------------------------------------------------

    @Override
    public boolean execute(
            String action,
            JSONArray args,
            CallbackContext cb
    ) {

        try {

            switch (action) {

                case "getConfig":
                    return getConfig(cb);

                case "setUser":
                    return setUser(args, cb);

                case "setTrackingConsent":
                    return setTrackingConsent(args, cb);

                // Add future native actions here.

                default:
                    return false;
            }

        } catch (Exception e) {

            cb.error("Datadog operation failed");

            return true;
        }
    }


    // ------------------------------------------------------------
    // Get configuration
    // ------------------------------------------------------------

    private boolean getConfig(
            CallbackContext cb
    ) throws Exception {

        JSONObject out = new JSONObject(
                publicConfig.toString()
        );

        out.put(
                "started",
                started
        );

        cb.success(out);

        return true;
    }


    // ------------------------------------------------------------
    // Set user
    // ------------------------------------------------------------

    private boolean setUser(
            JSONArray args,
            CallbackContext cb
    ) throws Exception {

        if (!started) {

            cb.error("Datadog not started");

            return true;
        }

        JSONObject user = args.optJSONObject(0);

        if (user == null) {
            user = new JSONObject();
        }

        Datadog.setUserInfo(
                user.optString("id", null),
                user.optString("name", null),
                user.optString("email", null),
                new HashMap<String, Object>()
        );

        cb.success();

        return true;
    }


    // ------------------------------------------------------------
    // Tracking consent
    // ------------------------------------------------------------

    private boolean setTrackingConsent(
            JSONArray args,
            CallbackContext cb
    ) throws Exception {

        if (!started) {

            cb.error("Datadog not started");

            return true;
        }

        String value = args.optString(
                0,
                "pending"
        );

        TrackingConsent consent;

        switch (value) {

            case "granted":

                consent = TrackingConsent.GRANTED;

                break;

            case "not_granted":

                consent = TrackingConsent.NOT_GRANTED;

                break;

            case "pending":

                consent = TrackingConsent.PENDING;

                break;

            default:

                cb.error("Invalid tracking consent");

                return true;
        }

        Datadog.setTrackingConsent(consent);

        cb.success();

        return true;
    }


    // ------------------------------------------------------------
    // WebView tracking
    // ------------------------------------------------------------

    private void enableWebViewTracking(
            List<String> hosts
    ) {

        if (Looper.myLooper() != Looper.getMainLooper()) {

            Log.w(
                    TAG,
                    "WebViewTracking must be enabled on the main thread"
            );

            return;
        }

        View view = webView.getView();

        if (view instanceof WebView) {

            WebViewTracking.enable(
                    (WebView) view,
                    hosts
            );

        } else {

            Log.w(
                    TAG,
                    "Cordova view is not an android.webkit.WebView"
            );
        }
    }


    // ------------------------------------------------------------
    // Configuration helpers
    // ------------------------------------------------------------

    private String pref(
            String name,
            String defaultValue
    ) {

        String value = preferences.getString(
                name,
                defaultValue
        );

        return value == null || value.trim().isEmpty()
                ? defaultValue
                : value.trim();
    }


    // ------------------------------------------------------------
    // Validate required configuration
    // ------------------------------------------------------------

    private static boolean isInvalid(
            String value
    ) {

        return value == null
                || value.trim().isEmpty()
                || NOT_SET.equalsIgnoreCase(value.trim())
                || value.trim().startsWith("$");
    }


    // ------------------------------------------------------------
    // Validate sampling rates
    // ------------------------------------------------------------

    private static float parseFloat(
            String value,
            float defaultValue
    ) {

        try {

            float result = Float.parseFloat(value);

            if (Float.isNaN(result)
                    || Float.isInfinite(result)
                    || result < 0f
                    || result > 100f) {

                return defaultValue;
            }

            return result;

        } catch (Exception e) {

            return defaultValue;
        }
    }


    // ------------------------------------------------------------
    // Parse WebView hostnames
    // ------------------------------------------------------------

    private static List<String> parseHosts(
            String csv
    ) {

        List<String> hosts = new ArrayList<>();

        if (csv == null || csv.trim().isEmpty()) {
            return hosts;
        }

        for (String host : csv.split(",")) {

            String trimmed = host.trim();

            if (!trimmed.isEmpty()) {
                hosts.add(trimmed);
            }
        }

        return hosts;
    }


    // ------------------------------------------------------------
    // Validate Datadog site
    // ------------------------------------------------------------

    private static boolean isValidSite(
            String site
    ) {

        if (site == null) {
            return false;
        }

        switch (site.trim().toUpperCase(Locale.ROOT)) {

            case "US1":
            case "US3":
            case "US5":
            case "EU1":
            case "AP1":

                return true;

            default:

                return false;
        }
    }


    // ------------------------------------------------------------
    // Convert Datadog site
    // ------------------------------------------------------------

    private static DatadogSite parseSite(
            String site
    ) {

        switch (site.trim().toUpperCase(Locale.ROOT)) {

            case "US1":
                return DatadogSite.US1;

            case "US3":
                return DatadogSite.US3;

            case "US5":
                return DatadogSite.US5;

            case "AP1":
                return DatadogSite.AP1;

            case "EU1":
                return DatadogSite.EU1;

            default:
                throw new IllegalArgumentException(
                        "Invalid Datadog site"
                );
        }
    }
}

