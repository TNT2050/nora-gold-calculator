package ir.noragold.calculator;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.graphics.Color;
import android.widget.Toast;

public class MainActivity extends Activity {
    private WebView webView;
    private long downloadId = -1;
    private Uri pendingInstallUri;
    private BroadcastReceiver downloadReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(17, 17, 17));
        getWindow().setNavigationBarColor(Color.rgb(10, 10, 10));
        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(11, 11, 11));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setSupportZoom(false);
        settings.setDefaultTextEncodingName("UTF-8");
        webView.addJavascriptInterface(new NoraAndroidBridge(), "NoraAndroid");
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);
        registerDownloadReceiver();
        webView.loadUrl("file:///android_asset/index.html");
    }

    private void registerDownloadReceiver() {
        downloadReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                    long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    if (id != downloadId) return;
                    DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
                    try (android.database.Cursor c = dm.query(q)) {
                        if (c != null && c.moveToFirst()) {
                            int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                                pendingInstallUri = dm.getUriForDownloadedFile(id);
                                if (pendingInstallUri != null) installApk(pendingInstallUri);
                                else toast("فایل دانلود شد اما آدرس نصب پیدا نشد.");
                            } else {
                                int reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                                toast("دانلود ناموفق بود. کد: " + reason);
                            }
                        }
                    } catch (Exception e) { toast("خطا در بررسی فایل دانلود شده."); }
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(downloadReceiver, filter);
    }

    private void installApk(Uri uri) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            pendingInstallUri = uri;
            Intent settingsIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(settingsIntent, 501);
            toast("اجازه نصب برنامه از این منبع را فعال کنید.");
            return;
        }
        try {
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (Exception e) { toast("بازکردن نصب‌کننده ناموفق بود."); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 501 && pendingInstallUri != null) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                Uri uri = pendingInstallUri;
                pendingInstallUri = null;
                installApk(uri);
            } else toast("اجازه نصب فعال نشد؛ برای نصب، اجازه را فعال کنید.");
        }
    }

    private void toast(String msg) { runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show()); }

    private class NoraAndroidBridge {
        @JavascriptInterface public String getVersion() {
            try {
                if (Build.VERSION.SDK_INT >= 28)
                    return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception e) { return "نامشخص"; }
        }
        @JavascriptInterface public void downloadApk(String url) {
            runOnUiThread(() -> {
                try {
                    if (url == null || !url.startsWith("https://")) { toast("لینک دانلود معتبر نیست."); return; }
                    DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                    request.setTitle("به‌روزرسانی نورا گلد");
                    request.setDescription("در حال دریافت نسخه جدید");
                    request.setMimeType("application/vnd.android.package-archive");
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    request.setDestinationInExternalFilesDir(MainActivity.this, Environment.DIRECTORY_DOWNLOADS, "NoraGold-update.apk");
                    downloadId = dm.enqueue(request);
                    toast("دانلود نسخه جدید شروع شد؛ اعلان دانلود را دنبال کنید.");
                } catch (Exception e) { toast("شروع دانلود ناموفق بود. اتصال اینترنت را بررسی کنید."); }
            });
        }
    }

    @Override protected void onDestroy() {
        if (downloadReceiver != null) {
            try { unregisterReceiver(downloadReceiver); } catch (Exception ignored) {}
        }
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}