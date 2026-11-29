package com.adetv.iptv;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.Window;
import android.view.WindowManager;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView webView;
    private final ExecutorService network = Executors.newFixedThreadPool(3);

    public class NativeBridge {
        @JavascriptInterface
        public void request(String url, String headersJson, String callbackId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    if (!(url.startsWith("http://") || url.startsWith("https://")))
                        throw new IllegalArgumentException("Only HTTP and HTTPS URLs are allowed");
                    connection = (HttpURLConnection) new URL(url).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("Accept", "application/json, text/plain, */*");
                    connection.setRequestProperty("User-Agent", "ADE-TV/1.0 Android");
                    JSONObject headers = new JSONObject(headersJson == null ? "{}" : headersJson);
                    java.util.Iterator<String> keys = headers.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        connection.setRequestProperty(key, headers.optString(key));
                    }
                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 400 ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) body.append(line);
                        }
                    }
                    result = "{\"status\":" + status + ",\"body\":" + JSONObject.quote(body.toString()) + "}";
                } catch (Exception e) {
                    result = "{\"status\":0,\"error\":" + JSONObject.quote(e.getMessage() == null ? "Network error" : e.getMessage()) + "}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final String payload = result;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.__adeNativeResponse(" + JSONObject.quote(callbackId) + "," + payload + ")", null);
                });
            });
        }
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new NativeBridge(), "ADE_NATIVE");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (webView != null) { webView.removeJavascriptInterface("ADE_NATIVE"); webView.destroy(); webView = null; }
        network.shutdownNow();
        super.onDestroy();
    }
}
