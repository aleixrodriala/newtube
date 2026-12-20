package com.newtube.mobile.ui.playback;

import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.ThemeMode;

/** YouTube's official embedded player, hosted by the YouTube IFrame Player API. */
public final class YouTubeEmbedActivity extends MobileActivity {
    public static final String EXTRA_VIDEO_ID = "com.newtube.mobile.extra.YOUTUBE_VIDEO_ID";

    private WebView mWebView;
    private FrameLayout mRoot;
    private View mCustomView;
    private WebChromeClient.CustomViewCallback mCustomViewCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeMode.applyPalette(this);
        super.onCreate(savedInstanceState);

        String videoId = getIntent().getStringExtra(EXTRA_VIDEO_ID);
        if (videoId == null || !videoId.matches("[A-Za-z0-9_-]{11}")) {
            finish();
            return;
        }

        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(Color.BLACK);
        mWebView = new WebView(this);
        mWebView.setBackgroundColor(Color.BLACK);
        mWebView.getSettings().setJavaScriptEnabled(true);
        mWebView.getSettings().setDomStorageEnabled(true);
        mWebView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        mWebView.getSettings().setAllowFileAccess(false);
        mWebView.getSettings().setAllowContentAccess(false);
        mWebView.setWebViewClient(new WebViewClient());
        mWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (mCustomView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                mCustomView = view;
                mCustomViewCallback = callback;
                mWebView.setVisibility(View.GONE);
                mRoot.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() {
                leaveFullscreen(true);
            }
        });

        mRoot.addView(mWebView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextColor(Color.WHITE);
        close.setTextSize(32);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(getString(R.string.mobile_mini_close));
        close.setBackgroundResource(R.drawable.bg_mobile_player_pill);
        close.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                getResources().getDimensionPixelSize(R.dimen.mobile_player_icon_button),
                getResources().getDimensionPixelSize(R.dimen.mobile_player_icon_button),
                Gravity.TOP | Gravity.START);
        int margin = (int) (8 * getResources().getDisplayMetrics().density + 0.5f);
        closeParams.setMargins(margin, margin, 0, 0);
        mRoot.addView(close, closeParams);
        setContentView(mRoot);

        mWebView.loadDataWithBaseURL("https://www.youtube.com", playerHtml(videoId),
                "text/html", "UTF-8", null);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mCustomView != null) {
                    leaveFullscreen(true);
                } else {
                    finish();
                }
            }
        });
    }

    private static String playerHtml(String videoId) {
        return "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">"
                + "<style>html,body,#player{margin:0;width:100%;height:100%;overflow:hidden;background:#000}</style>"
                + "</head><body><div id=\"player\"></div>"
                + "<script src=\"https://www.youtube.com/iframe_api\"></script><script>"
                + "var ytPlayer;function onYouTubeIframeAPIReady(){ytPlayer=new YT.Player('player',{"
                + "videoId:'" + videoId + "',width:'100%',height:'100%',"
                + "playerVars:{autoplay:1,controls:1,playsinline:1,rel:0,origin:'https://www.youtube.com'},"
                + "events:{onReady:function(e){e.target.playVideo();}}});}"
                + "</script></body></html>";
    }

    private void leaveFullscreen(boolean notifyPlayer) {
        if (mCustomView == null) {
            return;
        }
        mRoot.removeView(mCustomView);
        mCustomView = null;
        mWebView.setVisibility(View.VISIBLE);
        if (notifyPlayer && mCustomViewCallback != null) {
            mCustomViewCallback.onCustomViewHidden();
        }
        mCustomViewCallback = null;
    }

    private void pauseYouTube() {
        if (mWebView != null) {
            mWebView.evaluateJavascript(
                    "if(window.ytPlayer&&ytPlayer.pauseVideo)ytPlayer.pauseVideo();", null);
        }
    }

    @Override
    protected void onPause() {
        pauseYouTube();
        if (mWebView != null) {
            mWebView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mWebView != null) {
            mWebView.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        if (mWebView != null) {
            mWebView.loadUrl("about:blank");
            mWebView.destroy();
            mWebView = null;
        }
        super.onDestroy();
    }
}
