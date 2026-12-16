package kr.jintar.yuhaday;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** 웹사이트(유하의 일과)를 그대로 띄워서, 사이트와 앱이 늘 같은 화면·같은 일정을 보여 준다. */
public class MainActivity extends Activity {
    private WebView web;
    private boolean retrying;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#FFFDF6"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (u.toString().startsWith(Sched.SITE)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (!r.isForMainFrame() || retrying) return;
                retrying = true;
                // 인터넷이 끊기면 저장된 화면을 보여 주고, 30초 뒤 다시 시도한다.
                v.getSettings().setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
                v.loadUrl(Sched.SITE);
                ui.postDelayed(() -> {
                    retrying = false;
                    v.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                    v.loadUrl(Sched.SITE);
                }, 30000);
            }
        });
        setContentView(web);
        web.loadUrl(Sched.SITE);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        try { ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancelAll(); } catch (Exception ignored) {}
        new Thread(() -> Sched.reschedule(getApplicationContext(), Sched.fetch(getApplicationContext()))).start();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }
}
