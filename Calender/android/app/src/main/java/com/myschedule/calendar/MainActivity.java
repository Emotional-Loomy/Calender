package com.myschedule.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** 일정 달력 웹앱(assets/index.html)을 앱 안에서 실행하고, 위젯에 일정 데이터를 넘겨줍니다. */
public class MainActivity extends Activity {

    private static final int REQ_OPEN = 1, REQ_SAVE = 2;

    private WebView web;
    private ValueCallback<Uri[]> chooser;
    private String pendingData;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);

        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, REQ_OPEN);
                } catch (Exception e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        web.loadUrl("file:///android_asset/index.html");
    }

    /** 웹페이지(JS)에서 호출하는 기능 */
    private class Bridge {
        /** 일정이 바뀔 때마다 위젯용으로 저장하고 위젯을 갱신 */
        @JavascriptInterface
        public void sync(String json) {
            getSharedPreferences(CalWidget.PREFS, Context.MODE_PRIVATE)
                    .edit().putString(CalWidget.PREF_EVENTS, json).apply();
            CalWidget.updateAll(getApplicationContext());
        }

        /** 백업 파일 저장 (저장 위치는 사용자가 고름) */
        @JavascriptInterface
        public void saveFile(final String name, final String data) {
            pendingData = data;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, name);
                    startActivityForResult(i, REQ_SAVE);
                }
            });
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OPEN && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
        } else if (req == REQ_SAVE) {
            if (res == RESULT_OK && data != null && data.getData() != null && pendingData != null) {
                try {
                    OutputStream os = getContentResolver().openOutputStream(data.getData(), "wt");
                    if (os != null) {
                        os.write(pendingData.getBytes(StandardCharsets.UTF_8));
                        os.close();
                        Toast.makeText(this, "백업 파일을 저장했어요", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "저장하지 못했어요", Toast.LENGTH_SHORT).show();
                }
            }
            pendingData = null;
        }
    }

    @Override
    public void onBackPressed() {
        // 열려 있는 창(시트)이 있으면 먼저 닫고, 없으면 앱 종료
        web.evaluateJavascript(
                "(function(){var o=document.querySelector('.ov');if(o){document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}));return 1}return 0})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String v) {
                        if (!"1".equals(v)) MainActivity.super.onBackPressed();
                    }
                });
    }
}
