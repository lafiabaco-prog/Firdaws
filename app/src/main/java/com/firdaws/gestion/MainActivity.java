package com.firdaws.gestion;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private static final String HOST = "firdawsmultiservices.com";
    private static final String HOME = "https://" + HOST + "/gestion.html";
    private static final int REQ_FILE = 71;

    private WebView web;
    private ValueCallback<Uri[]> fileCb;

    private static final String ERR_HTML =
        "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
      + "<body style='font-family:sans-serif;text-align:center;padding:48px 24px;color:#17324D'>"
      + "<h2>Pas de connexion</h2><p>Vérifiez Internet puis réessayez.</p>"
      + "<button onclick=\"location.href='" + HOME + "'\" style='font-size:18px;padding:14px 28px;border:0;border-radius:12px;background:#17324D;color:#fff'>Réessayer</button>"
      + "</body></html>";

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sch = u.getScheme() == null ? "" : u.getScheme();
                if (("https".equals(sch) || "http".equals(sch)) && HOST.equals(u.getHost())) return false;
                if (!r.isForMainFrame() && !r.hasGesture()) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) v.loadDataWithBaseURL(HOME, ERR_HTML, "text/html", "UTF-8", null);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("OK", (d, w) -> r.confirm())
                    .setOnCancelListener(d -> r.confirm()).show();
                return true;
            }
            @Override
            public boolean onJsConfirm(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton("OK", (d, w) -> r.confirm())
                    .setNegativeButton("Annuler", (d, w) -> r.cancel())
                    .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("image/*");
                    startActivityForResult(Intent.createChooser(i, "Choisir une photo"), REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }
        });

        if (b != null) web.restoreState(b); else web.loadUrl(HOME);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && fileCb != null) {
            Uri[] r = null;
            if (res == RESULT_OK && data != null && data.getData() != null) r = new Uri[]{data.getData()};
            fileCb.onReceiveValue(r);
            fileCb = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    private File writePdf(String name, String b64) throws Exception {
        File dir = new File(getCacheDir(), "export");
        dir.mkdirs();
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!safe.toLowerCase().endsWith(".pdf")) safe += ".pdf";
        File f = new File(dir, safe);
        FileOutputStream o = new FileOutputStream(f);
        o.write(Base64.decode(b64, Base64.DEFAULT));
        o.close();
        return f;
    }

    private boolean has(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    public class Bridge {
        // Partage le PDF ; si un numéro est donné, ouvre directement la discussion WhatsApp du client.
        @JavascriptInterface
        public void sharePdf(final String name, final String b64, final String phone) {
            runOnUiThread(() -> {
                try {
                    File f = writePdf(name, b64);
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("application/pdf");
                    i.putExtra(Intent.EXTRA_STREAM, uri);
                    i.putExtra(Intent.EXTRA_SUBJECT, name);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    String ph = phone == null ? "" : phone.replaceAll("\\D", "");
                    if (ph.length() == 8) ph = "223" + ph;
                    String pkg = has("com.whatsapp") ? "com.whatsapp" : (has("com.whatsapp.w4b") ? "com.whatsapp.w4b" : null);
                    if (pkg != null && ph.length() >= 10) {
                        Intent w = new Intent(i);
                        w.setPackage(pkg);
                        w.putExtra("jid", ph + "@s.whatsapp.net");
                        try { startActivity(w); return; } catch (ActivityNotFoundException e) { }
                    }
                    startActivity(Intent.createChooser(i, "Partager la facture"));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Partage impossible", Toast.LENGTH_LONG).show();
                }
            });
        }

        // Ouvre le PDF dans la visionneuse du téléphone (impression possible depuis celle-ci).
        @JavascriptInterface
        public void openPdf(final String name, final String b64) {
            runOnUiThread(() -> {
                try {
                    File f = writePdf(name, b64);
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", f);
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(uri, "application/pdf");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(i); }
                    catch (ActivityNotFoundException e) {
                        Intent s = new Intent(Intent.ACTION_SEND);
                        s.setType("application/pdf");
                        s.putExtra(Intent.EXTRA_STREAM, uri);
                        s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(s, "Ouvrir avec"));
                    }
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Ouverture impossible", Toast.LENGTH_LONG).show();
                }
            });
        }
    }
}
