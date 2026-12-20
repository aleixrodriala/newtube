package com.newtube.mobile;

import android.app.Activity;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;

import com.liskovsoft.smartyoutubetv2.common.app.views.AddDeviceView;
import com.liskovsoft.smartyoutubetv2.common.app.views.AppDialogView;
import com.liskovsoft.smartyoutubetv2.common.app.views.BrowseView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelUploadsView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ChannelView;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.app.views.SearchView;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.app.views.WebBrowserView;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.MainApplication;
import com.liskovsoft.youtubeapi.app.AppServiceIntCached;
import com.liskovsoft.youtubeapi.service.YouTubeMediaItemService;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService;
import com.newtube.mobile.ui.adddevice.MobileAddDeviceActivity;
import com.newtube.mobile.ui.browse.MobileBrowseActivity;
import com.newtube.mobile.ui.channel.MobileChannelActivity;
import com.newtube.mobile.ui.channel.MobileChannelUploadsActivity;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.FeedCache;
import com.newtube.mobile.ui.common.ThemeMode;
import com.newtube.mobile.ui.dialog.MobileAppDialogActivity;
import com.newtube.mobile.ui.playback.MobilePlaybackActivity;
import com.newtube.mobile.ui.playback.YouTubeEmbedActivity;
import com.newtube.mobile.ui.playback.SystemPipBridge;
import com.newtube.mobile.ui.search.MobileSearchActivity;
import com.newtube.mobile.ui.settings.MobileSettingsActivity;
import com.newtube.mobile.ui.signin.MobileSignInActivity;
import com.newtube.mobile.ui.webbrowser.MobileWebBrowserActivity;

/**
 * stmobile flavor application class.
 *
 * Wave 1 vertical slice: keep every existing TV init (GlobalPreferences, exception
 * handler, the full {@link ViewManager} mapping for every other screen) by calling
 * {@code super.onCreate()}, then re-point only the {@link BrowseView} (Home) mapping
 * at the touch {@link MobileBrowseActivity}.
 *
 * Wave 2: also re-point the {@link PlaybackView} mapping at the touch
 * {@link MobilePlaybackActivity}. Without this, {@code PlaybackView} would still
 * resolve to the inherited TV mapping ({@code MainApplication.setupViewManager()}
 * registers it as {@code PlaybackView -> PlaybackActivity (Leanback), parent
 * BrowseActivity (Leanback)}), so tapping a video card would launch the Leanback
 * player on a touch phone instead of the new touch one.
 *
 * Wave 3: also re-point the {@link AppDialogView} mapping at the touch
 * {@link MobileAppDialogActivity} (parent: {@link MobileBrowseActivity}, mirroring TV's
 * {@code AppDialogView -> AppDialogActivity, parent BrowseActivity}). Without this override
 * every settings screen and every long-press context menu - which all funnel through
 * {@code AppDialogPresenter} - would still launch the Leanback {@code AppDialogActivity}.
 *

 * NOTE: We also re-point {@link ViewManager#setRoot}. The TV {@code MainApplication}
 * sets the root activity to the Leanback {@code BrowseActivity} inside
 * {@code setupViewManager()}. {@code ViewManager.startDefaultView()} (used by
 * {@code SplashPresenter}'s "last resort" intent-chain handler, i.e. a normal cold
 * launch from the launcher icon) falls back directly to that root Activity class -
 * not through the {@link #register} mapping - so without this override a fresh
 * install would briefly launch the Leanback Home before anything touch-specific ever
 * runs.
 */
public class MobileMainApplication extends MainApplication {
    /** BotGuard warmup for a process whose first Activity never draws (see onCreate). */
    private static final long TOKEN_WARMUP_FALLBACK_MS = 4_000;
    /** Held here: AppPrefs keeps its profile listeners weakly. */
    private PhoneOnlyPrefs mPhoneOnlyPrefs;
    /**
     * NEWTUBE(token-warmup): the static switch. true = the BotGuard warm-up (and the WEB
     * enrichment that would build the WebView on its own) waits for the open in flight to show its
     * first frame or fail; false = the warm-up runs after the first screen's frame, as in v20.
     * Debug and benchmark builds: setprop debug.arc.token_warmup frame (rollback) | open.
     */
    private static final boolean TOKEN_WARMUP_AFTER_OPEN = true;
    /** The longest a WEB enrichment waits for the open's first frame. */
    private static final long ENRICHMENT_MAX_HOLD_MS = 4_000;
    /**
     * NEWTUBE(wall-memory): the answer to the one-minute wall's "Unknown source error" (r11: a walled
     * visitor's VISIONOS and ANDROID_VR media 403 at 60.0 s; the recovery alternated them to the
     * reload cap), three switches, all on. Wall memory: every source whose media 403'd on a video
     * goes last for its recovery, and a wall benches (visitor, source) for 6 h, persisted
     * (VideoInfoService.setWallMemoryEnabled). VOD order: TV_TIZEN (anonymous signed out) and
     * ANDROID_REEL before ANDROID_VR, live unchanged (setVodVrLateEnabled). Re-roll + keep: the first
     * wall of VISIONOS or ANDROID_VR re-rolls the playback identity (the web session's visitor, not
     * the app's), budget 2 per 6 h, and the fresh one is kept for the next opens
     * (setPlaybackRerollEnabled, setPlaybackKeepEnabled). Debug and benchmark builds, rollback:
     * debug.arc.wall_memory 0, debug.arc.vod_vr_late 0, debug.arc.playback_reroll 0 (or all: signed
     * in too), debug.arc.playback_keep 0; also debug.arc.wall_memory_ttl_min N,
     * debug.arc.playback_reroll_budget N, debug.arc.poison_wall_s 60 (the synthetic wall).
     */
    private static final boolean WALL_MEMORY = true;
    private static final boolean VOD_VR_LATE = true;
    private static final boolean PLAYBACK_REROLL = true;
    private static final boolean PLAYBACK_KEEP = true;

    static {
        // HTTP/2 (mobile-only): unpin the API OkHttp client from HTTP/1.1. The pin dodges a
        // StreamResetException on old TV boxes; on phones it costs every InnerTube call its
        // multiplexing, and - worse - its liveness: only H2 carries the shared client's 10 s PING,
        // which keeps a carrier NAT mapping alive between calls and kills a dead connection.
        // Measured 2026-09-26 (Movistar LTE): pinned to HTTP/1.1, a /player POST reused a socket
        // idle for 76 s whose NAT mapping was gone and stalled 8 s (attempt-timeout, wasted ring
        // steps, first frame +9.2 s).
        // It has to win against EVERY path that builds the shared client, so it runs when this
        // class loads, before onCreate. It used to be a line deep inside onCreate; a round-3
        // call placed above it (VideoInfoService.setBotWallStore -> instance() -> Retrofit ->
        // OkHttpManager.getClient) built the client first, and the flag silently did nothing.
        // OkHttpManager now reports a late call. TV never calls this.
        OkHttpManager.setPreferHttp2(true);
    }

    @Override
    public boolean restorePictureInPictureFromLauncher(Activity launcher) {
        return SystemPipBridge.restoreFromLauncher(launcher);
    }

    @Override
    public void onCreate() {
        // The shell-protected benchmark fixture uses only bundled media. Suppress speculative
        // server warmups for that offline run; production builds never enable this path.
        boolean offlineBenchmark = (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG)
                && "1".equals(getDebugSystemProperty("debug.arc.benchmark_fixture"));
        // 403 playground: keep the persisted-app-info optimization independently switchable.
        // This must be read before the first AppService access; no user data is cleared.
        boolean forceFreshAppInfo = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                && "1".equals(getDebugSystemProperty("debug.arc.fresh_app_info"));

        // BENCHMARK ACCOUNT GUARD: a benchmark build never writes to the signed-in account's watch
        // history (watch-time pings, pause/resume/clear). The signed-in /player benchmark runs on
        // the owner's own account (-PsideBySide=auth, his OK 2026-09-29), and signing in used to
        // resume a paused history account-wide. Before anything can sign in or play.
        // One exception, for the minute-cut A/B (r11): the signed-out ".check" build sends the
        // anonymous playback and watch-time pings a release build sends when
        // debug.arc.anon_pings=1. Never ".auth", which is signed in to the owner's account.
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK) {
            boolean anonPings = getPackageName().endsWith(".check")
                    && "1".equals(getDebugSystemProperty("debug.arc.anon_pings"));
            com.liskovsoft.youtubeapi.service.AccountWrites.setHistoryBlocked(!anonPings);
            android.util.Log.d("NetPath", "bench account-writes historyBlocked=" + !anonPings);
        }

        // TTFF FIX (mobile-only, biggest click-to-play win): cap the DEFAULT video quality at 1080p
        // instead of the fixed high rung (~4K/FHD). The first media segment + decode is then <=1080p
        // (a 4K VP9 first frame dominates click-to-play time) and never 1440p/2160p, and phones only
        // display ~1080p anyway. The default is a *preset* whose resolution acts as a strict
        // selection ceiling (on media3 it maps to maxVideoSize constraints in Media3TrackAdapter),
        // so a 1080p preset reliably caps selection on every device. Set BEFORE super.onCreate() so
        // it's in place before PlayerData first restores state. Only changes the DEFAULT (unset) value -
        // a resolution the user explicitly picks is still persisted and honored. TV never calls this ->
        // TV default unchanged.
        PlayerData.setDefaultVideoFormatMax1080(true);

        // Keep ALL existing TV init: Conscrypt, GlobalPreferences, multidex, the
        // global exception handler and every other View->Activity mapping.
        super.onCreate();

        // Ordinary online videos use YouTube's official embedded player. Local downloads stay in
        // the native player because the IFrame player cannot read NewTube's private media files.
        PlaybackPresenter.setVideoOpenHandler(new PlaybackPresenter.VideoOpenHandler() {
            @Override
            public boolean handles(com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video) {
                return video != null && video.videoId != null && !video.isLocal();
            }

            @Override
            public void open(com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video) {
                Bundle extras = new Bundle();
                extras.putString(YouTubeEmbedActivity.EXTRA_VIDEO_ID, video.videoId);
                ViewManager.instance(MobileMainApplication.this)
                        .startActivity(YouTubeEmbedActivity.class, extras);
            }
        });

        // Release-visible launch milestones + the "first frame drawn" hook used below.
        LaunchMilestones.install(this);

        // Counts our started screens from the first one on, so a PiP the user opened from the
        // player menu is not "restored" by Home gaining focus under it (SystemPipBridge).
        SystemPipBridge.install(this);
        // A card tap on the video already playing in PiP or the mini player expands that player
        // instead of opening (and re-preparing) the same video again.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.VideoActionPresenter.setPlayingReturn(
                tapped -> com.newtube.mobile.ui.playback.PlayingReturn.bringToFront(this, tapped));

        // Settings > About ends with "Star NewTube on GitHub" and "Share NewTube" (phone strings,
        // so the rows are built here, not in the shared presenter).
        com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.AboutSimpleSettingsPresenter.setPhoneExtraRows(
                com.newtube.mobile.ui.about.AboutShareRows::create);

        // NETWORK FORENSICS (mobile-only): observe default-network replacements/capability changes
        // so a Wi-Fi -> 5G transition can be correlated with URL remints, media errors and ABR
        // resets. The monitor is read-only and logs no SSID, carrier, IP, DNS or account data.
        NetworkDiagnostics.start(this);

        // DIAGNOSTIC LOG (mobile-only): keep this app's own recent logcat lines in memory so
        // About > "Send diagnostic log" still holds a failure minutes later. Its own thread, and
        // the logcat spawn waits past launch; nothing is shared unless the user sends it.
        com.liskovsoft.smartyoutubetv2.common.misc.DiagnosticLog.start(this);

        // CAPTION DEFAULT MIGRATION (mobile-only, one-shot): the default caption look changed
        // from the TV yellow-on-semi preset to the official app's white-on-semi. The style index
        // is persisted inside the PlayerData blob even for users who never touched it, so
        // existing installs would keep yellow forever - rewrite the OLD default exactly once; any
        // style picked after this run sticks (the flag prevents re-migrating).
        android.content.SharedPreferences migrations =
                getSharedPreferences("newtube_migrations", MODE_PRIVATE);

        // THEME (issue #8, mobile-only): Settings > User interface > Theme - System default / Light /
        // Dark, applied before any screen exists. The first launch of this version picks the
        // default: System default on a new install, Dark on an install upgrading from the
        // dark-only app (so nothing changes colour on update). "Upgrading" is read off this
        // migrations file BEFORE the one-shot migrations below write to it: every version since
        // 2026-07 leaves an entry on its first launch (ThemeMode.isExistingInstall).
        ThemeMode.init(this, ThemeMode.isExistingInstall(this, migrations));
        com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.MainUISettingsPresenter.setPhoneTopRows(
                (context, presenter) -> {
                    java.util.List<com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem> options =
                            new java.util.ArrayList<>();
                    int current = ThemeMode.get();
                    int[][] choices = {
                            {R.string.mobile_theme_system, ThemeMode.SYSTEM},
                            {R.string.mobile_theme_light, ThemeMode.LIGHT},
                            {R.string.mobile_theme_dark, ThemeMode.DARK}};
                    for (int[] choice : choices) {
                        int mode = choice[1];
                        options.add(UiOptionItem.from(context.getString(choice[0]),
                                option -> ThemeMode.set(context, mode), current == mode));
                    }
                    presenter.appendRadioCategory(context.getString(R.string.mobile_theme), options);
                });

        if (!migrations.getBoolean("caption_style_white_default", false)) {
            PlayerData playerData = PlayerData.instance(this);
            java.util.List<com.liskovsoft.smartyoutubetv2.common.exoplayer.other.SubtitleStyle> styles =
                    playerData.getSubtitleStyles();
            int oldYellowSemiIdx = 4;
            int whiteSemiIdx = 1;
            if (styles.size() > oldYellowSemiIdx
                    && playerData.getSubtitleStyle() == styles.get(oldYellowSemiIdx)) {
                playerData.setSubtitleStyle(styles.get(whiteSemiIdx));
            }
            migrations.edit().putBoolean("caption_style_white_default", true).apply();
        }

        // WATCH LATER MENU ITEM (mobile-only, one-shot): "Save to Watch later" sits on every
        // YouTube card menu, but upstream ships it OFF by default. Flipping MENU_ITEM_DEFAULT
        // alone would only reach fresh installs - MainUIData's own upgrade path enables a new
        // default only for items MISSING from the persisted order list, and this one has always
        // been in it. So enable it exactly once here; disabling it afterwards sticks.
        if (!migrations.getBoolean("watch_later_menu_item", false)) {
            com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.instance(this)
                    .setMenuItemEnabled(com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.MENU_ITEM_ADD_TO_WATCH_LATER);
            migrations.edit().putBoolean("watch_later_menu_item", true).apply();
        }

        // DOWNLOADS SECTION (mobile-only, one-shot): the Downloads tab is a default section, but
        // SidebarService only seeds defaults on an EMPTY pinned list, i.e. on a fresh install.
        // Enable it once for existing installs; hiding it afterwards (section menu) sticks.
        if (!migrations.getBoolean("downloads_section", false)) {
            com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService.instance(this)
                    .enableSection(com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads.SECTION_ID, true);
            migrations.edit().putBoolean("downloads_section", true).apply();
        }

        // TV RECEIVER ROLES OFF (mobile-only, one-shot): Auto Frame Rate reprograms the display's
        // refresh mode per video, and "Remote control" keeps a foreground service listening so
        // other devices can drive this one - both TV roles. Their Settings rows are gone on the
        // phone (AppDataSourceManager), so an install that had either on could never turn it off.
        if (!migrations.getBoolean("tv_receiver_roles_off", false)) {
            PlayerData.instance(this).setAfrEnabled(false);
            com.liskovsoft.smartyoutubetv2.common.prefs.RemoteControlData remote =
                    com.liskovsoft.smartyoutubetv2.common.prefs.RemoteControlData.instance(this);
            if (remote.isDeviceLinkEnabled()) {
                remote.enableDeviceLink(false);
                com.liskovsoft.smartyoutubetv2.common.utils.Utils.updateRemoteControlService(this);
            }
            migrations.edit().putBoolean("tv_receiver_roles_off", true).apply();
        }

        // CARD MENU (mobile-only, one-shot): Share on every card menu next to Download, like
        // YouTube's, and "Block the channel" below "Play next" - but only for a menu nobody has
        // customised (CardMenuMigration); a user's own order or a Share they turned off stays.
        if (!migrations.getBoolean("card_menu_share_block_order_v2", false)) {
            CardMenuMigration.applyIfDefault(com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData.instance(this));
            migrations.edit().putBoolean("card_menu_share_block_order_v2", true).apply();
        }

        // SETTINGS (issue #2, mobile-only): the values the phone Settings have no row for, pinned at
        // every start and on every profile change (PhoneOnlyPrefs says which and why).
        mPhoneOnlyPrefs = new PhoneOnlyPrefs(this);
        mPhoneOnlyPrefs.install();

        // NOTE(buffering): the back-buffer / start-gate / forward-buffer tuning that used to be
        // pushed into the legacy engine here (ExoPlayerInitializer.set*Override) moved into the
        // media3 engine itself - see Media3PlayerInitializer (back 120s, start gate 1000/2500ms).

        // PLAYER SOURCES (mobile-only): the phone's /player walk, signed in and signed out, asks
        // the sources in the order PhoneSourcePlanner writes down (netbench LANES.md, measured on
        // the Pixel over LTE and Wi-Fi and, signed in, on the owner's account):
        //   VISIONOS -> TV_TIZEN -> WEB_EMBED -> ANDROID_VR -> an unproven tail.
        // Signed in, TV_TIZEN carries the account and is always second: the one account shape that
        // serves (ordinary, both kinds of 18+ and made for kids, 4 of 4, 2026-09-29), where the old
        // heads TV_DOWNGRADED / TV answered with media that 403s or SABR only on every video.
        // Signed out, TV_TIZEN is asked without the account only after a content refusal
        // (made-for-kids videos, issue #5: 11 of 11 on LTE at the second request). An age gate
        // WEB_EMBED cannot serve either is settled there instead of walking eight clients. It
        // replaces upstream's ring bent by a stack of phone gates. TV never calls this.
        // It also turns on the player-JS gate: when YouTube ships a new player, VISIONOS and
        // ANDROID_VR (nothing to decipher) send /player once the JS is read instead of after its
        // ~1-3 s V8 validation, which runs in the background. Rollback: debug.arc.player_js_gate 0.
        VideoInfoService.setPreferNoPotClient(true);

        // HLS FOR VOD (mobile-only): an answer whose adaptive formats carry no URL (SABR-only) but
        // that carries an HLS manifest plays over the manifest, from the sources measured to serve
        // it (VodDelivery: WEB_EMBED, about one answer in three), with the manifest's throttling
        // challenge solved and behind the pre-roll readiness gate. Until now such an answer was
        // unplayable. Pixel LTE 2026-09-29: dQw4w9WgXcQ and wGltuo1B1sM played over HLS at the
        // pre-roll time. Rollback in debug and benchmark builds: setprop debug.arc.hls_vod 0.
        com.liskovsoft.youtubeapi.videoinfo.models.VodDelivery.setHlsEnabled(true);

        // KIDS CHANNEL MEMORY (mobile-only): a channel one of whose videos VISIONOS refused and
        // TV_TIZEN served (made for kids: issue #5) is remembered for the process, and its next
        // video opened from a card or the next-video slot asks TV_TIZEN first: one /player
        // instead of two, ~0.25 s of first frame on the Pixel 9. A benched TV_TIZEN, a recovery
        // walk or a bot wall ignores it; any answer but a serve from TV_TIZEN drops the channel
        // (NetPath kids-channel lines). Rollback in debug and benchmark builds: setprop
        // debug.arc.kids_channel 0.
        VideoInfoService.setKidsChannelHintEnabled(true);

        // LIVE CARD (mobile-only): a video opened from an item that says "live" (the card's badge,
        // the next-video slot) asks ANDROID_VR, the live-DASH source, first and VISIONOS second;
        // every live walk used to spend a VISIONOS round trip on an HLS answer it never played
        // (11 of 11, ~110-200 ms on Wi-Fi, 240-350 on LTE). A stale flag costs one request.
        // Rollback in debug and benchmark builds: setprop debug.arc.live_card 0.
        VideoInfoService.setLiveCardHintEnabled(true);

        // KIDS RECOVERY ORDER (mobile-only): the reload after a media failure of a video VISIONOS or
        // ANDROID_VR refused as made for kids moments ago asks only TV_TIZEN and WEB_EMBED before
        // the rest (v20 emulator: six SABR-only answers first, 8.3 s to the first frame). On in
        // the engine; rollback in debug and benchmark builds: setprop debug.arc.recovery_kids 0.

        // EMBED IDENTITY RE-ROLL (mobile-only): a WEB_EMBED answer that is SABR-only (HLS only) is
        // the embed visitor's bucket, not the video's (11 of 60 visitors, every time); it plays as
        // it is, and the identity is replaced in the background, at most once per 6 h, so the next
        // WEB_EMBED open gets DASH (~550 ms sooner on the Pixel's 18+ opens). Rollback in debug and
        // benchmark builds: setprop debug.arc.embed_reroll 0.
        VideoInfoService.setEmbedRerollEnabled(true);

        // HLS CHALLENGE FOLD (mobile-only): the HLS-for-VOD manifest's "/n/" challenge is solved in
        // the answer's bulk solve instead of a second V8 run (65-195 ms on the Pixel). Rollback in
        // debug and benchmark builds: setprop debug.arc.hls_n_fold 0.
        VideoInfoService.setFoldHlsChallenge(true);

        // SIGNATURE-SOLVER RUNTIME (mobile-only): the solver disposed its V8 runtime after EVERY
        // solve, so each open rebuilt the heap and re-evaluated the solver lib on the critical path
        // -- and the existing async warmup was undone by the very first video. Keep it alive and
        // release it on memory pressure instead (see onTrimMemory). TV boxes are far more
        // memory-constrained and keep the historical dispose-every-time behaviour.
        VideoInfoService.setKeepSigRuntimeAlive(true);

        // PLAYER PO TOKEN (mobile-only): stays OPT-IN. yt-dlp's `not_required_with_player_token`
        // is set for android_vr on all three GVS protocols, so attesting the /player request
        // should make the media URLs it returns stop needing a token. MEASURED ON THE PIXEL 9,
        // 2026-09-07 13:14-13:15, one video per arm with debug.arc.player_client=ANDROID_VR: it
        // does not. Both arms played, then died on the same deep-range 403 about nine seconds in
        //   pot off (playerPot=n, L_jWHffIx5E): first-frame +924,  load[E-http] code=403 at
        //                                       req=854906+158684
        //   pot on  (playerPot=y, fJ9rUzIMcZQ): first-frame +1395, load[E-http] code=403 at
        //                                       req=991541+181034
        // which is exactly the wall yt-dlp recorded on 2026-08-17 ("ALL formats ... are 403'd
        // with version 1.65.10", commit dae52d8) before dropping the client. Attesting does not
        // buy it back, so paying a BotGuard mint for it is cost without benefit.
        //
        // We no longer need to rescue that client anyway: VISIONOS now leads the fallback (see
        // VideoInfoService's token-free injection) and served 140 media loads across two sessions
        // in the same round with zero errors and zero 403s. ANDROID_VR is a late fallback again,
        // not the route. Keep the flag for re-measuring if YouTube's enforcement moves.
        //
        // What DID have to change is correctness, and that is not gated on this flag:
        // PoTokenGate now separates the /player request body from googlevideo media URLs, so a
        // Web-minted token can never be appended to a non-Web client's media URLs.
        // Re-measure with: adb shell setprop debug.arc.player_pot 1 (then force-stop).

        // 403 PLAYGROUND (debug and benchmark builds): force one /player client and disable the
        // fallback ring so client/token behavior is independently measurable on the connected
        // device. Benchmark builds too since the in-app source benchmark (netbench phase 1): only
        // they time like a release. Re-read on process start; the scripts set the property, then
        // force-stop the app. Nothing here is read unless its property is set.
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK) {
            String forcedClient = getDebugSystemProperty("debug.arc.player_client");
            // Android's setprop cannot reliably clear a property with an empty value, so the
            // playground uses "none" as its explicit off sentinel.
            if (!forcedClient.isEmpty() && !"none".equalsIgnoreCase(forcedClient)
                    && !VideoInfoService.setDebugForcedClient(forcedClient)) {
                android.util.Log.w("NetPath", "unknown debug.arc.player_client=" + forcedClient);
            }

            // DELIVERY ROLLBACK: "0" stops playing SABR-only VOD answers over their HLS manifest
            // (see HLS FOR VOD above), to compare against the old behaviour.
            if ("0".equals(getDebugSystemProperty("debug.arc.hls_vod"))) {
                com.liskovsoft.youtubeapi.videoinfo.models.VodDelivery.setHlsEnabled(false);
                android.util.Log.w("NetPath", "hls for vod disabled (debug)");
            }

            // TOKEN SWITCH: "v4" builds the web-pot session with PoTokenWebView4 (upstream's port of
            // bgutil PR #243: the youtube.com homepage's challenge with that page's ytcfg/EVENT_ID,
            // then /att/get, then the current generator) instead of PoTokenWebView's WAA Create, to
            // measure it on the device before it becomes a default. The web-pot-session line says
            // which challenge minted (challenge=homepage|att-get|legacy). Set before the warm-up below.
            if ("v4".equals(getDebugSystemProperty("debug.arc.pot_gen"))) {
                com.liskovsoft.youtubeapi.app.potokennp2.misc.PoTokenGeneratorSwitch.select(
                        com.liskovsoft.youtubeapi.app.potokennp2.misc.PoTokenGeneratorSwitch.V4);
                android.util.Log.w("NetPath", "pot generator v4 enabled (debug)");
            }

            // READINESS ROLLBACK: "0" stops holding back the media of answers with pre-roll ads
            // (see com.newtube.mobile.player.ReadinessGate), to compare against the old behaviour.
            if ("0".equals(getDebugSystemProperty("debug.arc.readiness"))) {
                com.newtube.mobile.player.ReadinessGate.setEnabled(false);
                android.util.Log.w("NetPath", "readiness gate disabled (debug)");
            }

            // SOURCE BENCHMARK: devicePlaybackCapabilities.supportXhr for every client -
            // "true" / "false", or "absent" to omit the block (yt-dlp's shape). WEB_EMBED only
            // gets URLs with it off; whether other clients do is what the benchmark measures.
            String supportXhr = getDebugSystemProperty("debug.arc.support_xhr").toLowerCase(java.util.Locale.US);
            if (supportXhr.equals("true") || supportXhr.equals("false") || supportXhr.equals("absent")) {
                com.liskovsoft.youtubeapi.common.helpers.DebugRequestOverrides.setSupportXhr(supportXhr);
                android.util.Log.w("NetPath", "bench supportXhr override=" + supportXhr);
            }

            // TTFF PLAYGROUND (debug builds only): "0" restores warming the media host only after
            // the signature transform. Lets both arms of a paired A/B run from ONE apk - an install
            // between arms takes long enough that the cellular link itself moves.
            if ("0".equals(getDebugSystemProperty("debug.arc.early_preconnect"))) {
                com.liskovsoft.youtubeapi.common.helpers.MediaHostPreconnect.setEarlyEnabled(false);
                android.util.Log.w("NetPath", "early media-host preconnect disabled (debug)");
            }

            // Same idea for the retained signature-solver runtime.
            if ("0".equals(getDebugSystemProperty("debug.arc.keep_sig_runtime"))) {
                VideoInfoService.setKeepSigRuntimeAlive(false);
                android.util.Log.w("NetPath", "sig-runtime keep-alive disabled (debug)");
            }

            // SIGNED-IN HEAD A/B: "1" asks the account route (TV_TIZEN with the account) first instead
            // of second when signed in (netbench LANES.md section 2.1). Off by default.
            if ("1".equals(getDebugSystemProperty("debug.arc.account_first"))) {
                VideoInfoService.setAccountRouteFirst(true);
                android.util.Log.w("NetPath", "account route first (debug)");
            }

            // V8 PLAYER MEMO ROLLBACK: "0" re-evaluates the whole player JS on every signature/n
            // solve, as before (206-240 ms per TV_TIZEN / WEB_EMBED / MWEB answer on the Pixel 9;
            // see VideoInfoService.setSigSolverMemoEnabled). Compare memo=hit|miss|off on v8-run.
            if ("0".equals(getDebugSystemProperty("debug.arc.v8_memo"))) {
                VideoInfoService.setSigSolverMemoEnabled(false);
                android.util.Log.w("NetPath", "v8 player memo disabled (debug)");
            }

            // PLAYER-JS GATE ROLLBACK: "0" makes every /player wait for a new player JS's V8
            // validation again, as before (see VideoInfoService.setPlayerJsGateEnabled). On, a
            // VISIONOS/ANDROID_VR request goes once the JS is read: compare the player-js-gate
            // lines (request waitMs, validated ms) and player-http[S] against the tap.
            if ("0".equals(getDebugSystemProperty("debug.arc.player_js_gate"))) {
                VideoInfoService.setPlayerJsGateEnabled(false);
                android.util.Log.w("NetPath", "player-js gate disabled (debug)");
            }

            // KIDS CHANNEL ROLLBACK: "0" turns the kids channel memory off: nothing is remembered
            // and every open walks the lane's order as before (see
            // VideoInfoService.setKidsChannelHintEnabled). On, the second video of a kids channel
            // logs kids-channel hint and asks one /player.
            if ("0".equals(getDebugSystemProperty("debug.arc.kids_channel"))) {
                VideoInfoService.setKidsChannelHintEnabled(false);
                android.util.Log.w("NetPath", "kids channel memory disabled (debug)");
            }

            // v21 ROLLBACKS: "0" restores the v20 behaviour of each (see the switches above).
            if ("0".equals(getDebugSystemProperty("debug.arc.live_card"))) {
                VideoInfoService.setLiveCardHintEnabled(false);
                android.util.Log.w("NetPath", "live card hint disabled (debug)");
            }
            if ("0".equals(getDebugSystemProperty("debug.arc.recovery_kids"))) {
                VideoInfoService.setRecoveryKidsOrderEnabled(false);
                android.util.Log.w("NetPath", "kids recovery order disabled (debug)");
            }
            if ("0".equals(getDebugSystemProperty("debug.arc.embed_reroll"))) {
                VideoInfoService.setEmbedRerollEnabled(false);
                android.util.Log.w("NetPath", "embed identity re-roll disabled (debug)");
            }
            if ("0".equals(getDebugSystemProperty("debug.arc.hls_n_fold"))) {
                VideoInfoService.setFoldHlsChallenge(false);
                android.util.Log.w("NetPath", "hls challenge fold disabled (debug)");
            }

            // PLAYER-POT PLAYGROUND: "1" attests ANDROID_VR's /player request. Opt-IN, because
            // the 2026-09-07 A/B showed it does not prevent that client's deep-range 403 -- see
            // the measured numbers at the setPlayerPotEnabled site above.
            if ("1".equals(getDebugSystemProperty("debug.arc.player_pot"))) {
                VideoInfoService.setPlayerPotEnabled(true);
                android.util.Log.w("NetPath", "player PO token enabled for ANDROID_VR (debug)");
            }

            // WEB-AUTH PLAYGROUND: "1" lets WEB_EMBED carry the account on /player, in its usual
            // place in the walk -- yt-dlp's signed-in head since 2026-08-18 (commit 5d5b634).
            // MEASURED 2026-09-07 ON THE PIXEL 9 -- IT DOES NOT WORK. Keep it off.
            //
            // The motivation was real: every authenticated TVHTML5 request currently answers
            // "reload page", so the phone is served anonymously (`client=VISIONOS ... auth=n` on
            // every winning line of that round), which silently costs age-restricted/members-only
            // videos and server-side history. But YouTube rejects our credential on this client
            // outright -- three opens, three identical failures:
            //   player-http[C] rid=8 code=400 ... clen=141
            //   player-http[E] rid=8 code=400 body={"error":{"code":400,
            //       "message":"Request contains an invalid argument.", ... "reason":"badRequest"}}
            // Not 401, not "ignored and served anonymously" -- a hard 400 before any playability
            // verdict. Note the SAME string is already sitting above WEB_CREATOR in AppClient:
            // upstream met this years ago. InnerTube will not take an OAuth bearer on a web
            // client; yt-dlp's web_embedded head works because it sends cookie-derived
            // SAPISIDHASH, and yt-dlp removed OAuth support entirely (_base.py `_perform_login`).
            // Restoring authenticated playback needs a different credential, not a different
            // client, so that is the thread to pull next -- not this flag.
            //
            // Left in place because it is cheap and self-correcting: when on, WEB_EMBED burns one
            // round trip on the 400 and the walk goes on to the next source. Re-run it if
            // YouTube's auth handling changes. The verdict signal is
            // srvAuth= on the player-result line, NOT auth= (that is only what we sent).
            // "1" keeps its original meaning (WEB_EMBED). A client NAME points the same gate
            // somewhere else: the 400 above was only ever measured on WEB_EMBED, so it is equally
            // consistent with "web clients refuse an OAuth bearer" and with "the EMBED context
            // refuses this request". debug.arc.web_auth=WEB separates the two in one round trip.
            String webAuth = getDebugSystemProperty("debug.arc.web_auth");
            if ("1".equals(webAuth)) {
                VideoInfoService.setWebEmbedAuthEnabled(true);
                android.util.Log.w("NetPath", "WEB_EMBED account auth enabled (debug)");
            } else if (webAuth != null && !webAuth.trim().isEmpty()) {
                if (VideoInfoService.setWebAuthClient(webAuth)) {
                    android.util.Log.w("NetPath", "web account auth enabled (debug) client=" + webAuth);
                } else {
                    android.util.Log.w("NetPath", "unknown debug.arc.web_auth=" + webAuth);
                }
            }

            // ...and for the cold-open arm of the eager watch-page fetch ("0" = the fetch waits
            // for onVideoLoaded on a cold open, as it did before the park/replay mechanism).
            if ("0".equals(getDebugSystemProperty("debug.arc.eager_cold"))) {
                SuggestionsController.setEagerColdOpenEnabled(false);
                android.util.Log.w("NetPath", "cold-open eager suggestions disabled (debug)");
            }

            // WALK REPLAY: one player-playability NetPath line per /player answer, with what the
            // walk reads that player-result does not carry (reason and subreason as sent, the age
            // gate marker, live signals, a rental's trailer), so appbench's logs become exact
            // fixtures for MediaServiceCore's VideoInfoReplayTest (replay_fixtures.py). Release
            // builds never log it.
            com.liskovsoft.youtubeapi.videoinfo.V2.PlayabilityLog.setEnabled(true);

            // BOT-WALL SIMULATION (debug builds only): debug.arc.botwall anon|all|<CLIENT,...>
            // answers the chosen /player requests with YouTube's "not a bot" wall. See DebugBotWall.
            com.newtube.mobile.player.DebugBotWall.install();
        }

        // LIVE ROUTING (mobile-only): VISIONOS and WEB_EMBED answer live videos HLS-only (no
        // dashManifestUrl -> no LiveDashManifestParser DVR), and on pot-enforcing networks WEB_EMBED's
        // HLS segments 403 instantly regardless of client-side pot placement (manifest /pot/ path
        // param AND per-URL pot= both verified dead on-device). Hold the HLS answer and walk on to
        // the dash-manifest client (ANDROID_VR) for live. TV_TIZEN's live answer (formats only, no
        // manifest) does not play in this app (signed in, 2026-09-29), so it is never a live route.
        VideoInfoService.setPreferDashManifestForLive(true);

        // LIVE DASH-INFO PROBE (mobile-only): every live open used to fire up to six serial
        // googlevideo GETs (shared OkHttp, not Cronet) inside the /player transform, before the
        // result reached the player, to size the GENERATED live MPD. That MPD is only opened when a
        // live stream has neither a DASH nor an HLS manifest url - with either one the loader opens
        // the manifest url and media3 reads the live window from it. So skip the probe exactly
        // then (NetPath: live-dashinfo skipped reason=dash-manifest|hls-manifest); manifest-less
        // live keeps the synchronous probe. TV never calls this.
        VideoInfoService.setSkipLiveDashInfoWithManifest(true);

        // BOT-WALL MEMORY (mobile-only): the walled network attachments, their probe backoff and
        // the account route's benches survive a restart within the boot, so a cold open under a
        // wall resumes its short plan instead of re-walking the ring. Restored off the main
        // thread; see VideoInfoService.setBotWallStore. TV never calls this.
        VideoInfoService.setBotWallStore(new com.newtube.mobile.player.BotWallPrefsStore(this));

        // EMBED IDENTITY MEMORY (mobile-only): WEB_EMBED's embed-page identity (flags + the visitor
        // they are bound to) survives a restart inside its 6 h TTL, so a new process's first
        // WEB_EMBED /player no longer waits for the embed page: 218-236 ms after a warm connection,
        // ~390 ms cold (Pixel 9 LTE, netbench ttff-analysis 2026-09-29). Read on that first ask,
        // from the file the bot-wall restore above already loads; a refused (152) pair is dropped
        // from disk too. Setting the store does not load YtCfgService, so the shared OkHttp client
        // is not built here. Debug A/B: setprop debug.arc.embed_persist 0. TV never calls this.
        if ((com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK)
                && "0".equals(getDebugSystemProperty("debug.arc.embed_persist"))) {
            android.util.Log.w("NetPath", "embed identity persistence disabled (debug)");
        } else {
            com.liskovsoft.youtubeapi.innertube.ytcfg.EmbedIdentityPersistence.setStore(
                    new com.newtube.mobile.player.EmbedIdentityPrefsStore(this));
        }

        // THE ONE-MINUTE WALL (mobile-only, see WALL_MEMORY): wall memory, the VOD order, and the
        // playback identity re-roll + keep. The app's persistent visitor (Home, /next, search,
        // TV_TIZEN/IOS/ANDROID_REEL) is never re-rolled. Walls, budget and the kept identity are
        // persisted beside the route records.
        VideoInfoService.setWallMemoryStore(new com.newtube.mobile.player.PlaybackIdentityPrefsStore(
                this, com.newtube.mobile.player.PlaybackIdentityPrefsStore.KEY_WALLS));
        VideoInfoService.setPlaybackIdentityStore(
                new com.newtube.mobile.player.PlaybackIdentityPrefsStore(this));
        VideoInfoService.setWallMemoryEnabled(WALL_MEMORY);
        VideoInfoService.setVodVrLateEnabled(VOD_VR_LATE);
        VideoInfoService.setPlaybackRerollEnabled(PLAYBACK_REROLL);
        VideoInfoService.setPlaybackKeepEnabled(PLAYBACK_KEEP);
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK) {
            String wallMemory = getDebugSystemProperty("debug.arc.wall_memory");
            if ("1".equals(wallMemory) || "0".equals(wallMemory)) {
                VideoInfoService.setWallMemoryEnabled("1".equals(wallMemory));
                android.util.Log.w("NetPath", "wall-memory " + ("1".equals(wallMemory) ? "on" : "off") + " (debug)");
            }
            String wallTtl = getDebugSystemProperty("debug.arc.wall_memory_ttl_min");
            if (wallTtl.matches("[0-9]{1,4}")) {
                VideoInfoService.setWallMemoryTtlMs(Long.parseLong(wallTtl) * 60_000L);
                android.util.Log.w("NetPath", "wall-memory ttl=" + wallTtl + "min (debug)");
            }
            String reroll = getDebugSystemProperty("debug.arc.playback_reroll");
            if ("1".equals(reroll) || "on".equals(reroll) || "all".equals(reroll)) {
                VideoInfoService.setPlaybackRerollEnabled(true);
                VideoInfoService.setPlaybackRerollSignedIn("all".equals(reroll));
                android.util.Log.w("NetPath", "playback identity re-roll on (debug) lanes="
                        + ("all".equals(reroll) ? "both" : "signed-out"));
            } else if ("0".equals(reroll)) {
                VideoInfoService.setPlaybackRerollEnabled(false);
                android.util.Log.w("NetPath", "playback identity re-roll off (debug)");
            }
            String keep = getDebugSystemProperty("debug.arc.playback_keep");
            if ("1".equals(keep) || "0".equals(keep)) {
                VideoInfoService.setPlaybackKeepEnabled("1".equals(keep));
                android.util.Log.w("NetPath", "playback identity keep " + ("1".equals(keep) ? "on" : "off") + " (debug)");
            }
            String budget = getDebugSystemProperty("debug.arc.playback_reroll_budget");
            if (budget.matches("[0-9]{1,2}")) {
                VideoInfoService.setPlaybackRerollBudget(Integer.parseInt(budget));
            }
            String vodVrLate = getDebugSystemProperty("debug.arc.vod_vr_late");
            if ("1".equals(vodVrLate) || "0".equals(vodVrLate)) {
                VideoInfoService.setVodVrLateEnabled("1".equals(vodVrLate));
                android.util.Log.w("NetPath", "vod-vr-late " + ("1".equals(vodVrLate) ? "on" : "off") + " (debug)");
            }
            // NEWTUBE(wall-swap): rollback of the seamless swap (MediaRepoint): the wall's 403 is
            // fatal again and the reload recovers, as in 1.11.0-1.15.x.
            if ("0".equals(getDebugSystemProperty("debug.arc.wall_swap"))) {
                com.newtube.mobile.player.MediaRepoint.setEnabled(false);
                android.util.Log.w("NetPath", "wall-swap off (debug)");
            }
            String wall = getDebugSystemProperty("debug.arc.poison_wall_s");
            if (wall.matches("[0-9]{1,4}") && Integer.parseInt(wall) > 0) {
                VideoInfoService.setDebugPlaybackWall(true);
                android.util.Log.w("NetPath", "synthetic playback wall at " + wall + " s (debug)");
            }
        }

        // GUEST IDENTITY: a bot challenge on the anonymous partition keeps the visitor the app
        // already has, like TV; the anonymous cooldown reorders the ring and BotWallBook limits
        // walled requests. VideoInfoService.setRotateVisitorOnAnonChallenge(true) used to be called
        // here (2026-09-07) and replaced the PERSISTENT visitor -- Home, /next, search, signed-out
        // history -- on every challenge. It did not rescue either wall we observed: on 09-25 LTE
        // it made seven new identities in about two minutes and none of the 140 anonymous answers
        // that followed was OK, and on 07-27 a brand-new visitor was challenged 7/7. Why those
        // walls happened (IP, client, attestation, session) is unproven; the identity cost is not.
        // Evidence and the dormant web-pot-only variant (one line here re-enables it):
        // VideoInfoService.rotateAnonymousIdentity.

        // STORYBOARD TRIM (mobile-only): the touch UI has no seek-preview thumbnails yet
        // (MobilePlaybackActivity.loadStoryboard is a stub), but a winning client without a
        // storyboard spec fires a deferred IOS /player per non-live open purely to refetch that
        // spec. Skip the refetch until the UI consumes storyboards; specs that arrive free with
        // an extended-HLS fetch are still applied.
        VideoInfoService.setSkipStoryboardEnrichment(true);

        // FEED FIRST-PAINT (mobile-only): emit the Subscriptions grid after ONE /browse instead
        // of blocking behind the TV pre-combine loop (up to 10 serial continuations gathering
        // 60+ items purely so live streams can float over page-1 items — measured 4.6s of blank
        // skeleton on a roaming link, 4 of the 5 requests spent before anything painted). Page 1
        // keeps its own live-first sort; deeper pages arrive via normal scroll pagination.
        // TV never calls this -> TV keeps the combined-window sort unchanged.
        com.liskovsoft.youtubeapi.browse.v2.BrowseServiceGates.setSkipContinuationPreCombine(true);

        // SEARCH HISTORY (mobile-only): a typed query the suggest endpoint has nothing for used to
        // list the user's WHOLE search history as its suggestions; now only the past searches that
        // match it. The empty field still shows the full history. TV never calls this.
        com.liskovsoft.youtubeapi.search.v2.SearchServiceGates.setHistoryMatchesQuery(true);

        // PHONE UI (mobile-only): shared settings screens, card menus and sharing take their phone
        // form - TV-only settings rows hidden, menus that close and confirm with a Snackbar, share
        // sheets instead of the TV "open with" chooser. TV never calls this (PhoneUi).
        com.liskovsoft.smartyoutubetv2.common.misc.PhoneUi.setEnabled(true);

        // NO NOTIFICATIONS (mobile-only): YouTube refuses the notification inbox to the TV sign-in
        // (HTTP 400 signed in and out, 2026-09-30), so the phone shows no Notifications section: not
        // in the You panel, Set-up sections or Boot to section (SidebarService). Prefs untouched.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService.setNotificationsSectionHidden(true);

        // UPDATES (mobile-only): the launch check and Settings > About > Check for updates go to the
        // phone's update sheet - notes first, download on Update with progress, then the installer -
        // instead of the TV flow that downloaded the APK in silence and pinned an "Update" section.
        // TV never calls this (AppUpdatePresenter). A -Pfdroid build has no updater at all.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AppUpdatePresenter.setInAppUpdatesDisabled(
                !com.liskovsoft.smartyoutubetv2.tv.BuildConfig.IN_APP_UPDATES);
        com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AppUpdatePresenter.setPhoneUpdates(
                new com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AppUpdatePresenter.PhoneUpdates() {
                    @Override
                    public void checkOnLaunch(Context context) {
                        com.newtube.mobile.update.AppUpdates.instance(MobileMainApplication.this).checkOnLaunch();
                    }

                    @Override
                    public void showUpdateScreen(Context context) {
                        com.newtube.mobile.ui.update.MobileUpdateActivity.startCheck(
                                context != null ? context : MobileMainApplication.this);
                    }
                });

        // FEED FIRST-PAINT (mobile-only, round 2): Home's eager row-pad continuations exist to
        // fill short TV shelf rows to MIN_ROW_GROUP_SIZE=5; the phone flattens every row into one
        // grid, so they were ~6 invisible serial /browse continuations (~350KB) racing the first
        // paint. Scroll-end pagination is untouched. And at boot the view used to select the boot
        // section twice (refreshSections tail + onViewInitialized tail), disposing the in-flight
        // load and resubscribing the same observable — skip the redundant refocus. TV never calls
        // these -> TV shelf fill + focus behavior unchanged.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.setRowPadContinuationsDisabled(true);
        com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.setSkipRedundantRefocusLoad(true);

        // FEED LAUNCH (mobile-only, round 3): signed-in Home drained its whole section list at
        // launch - the first /browse plus 6 serial continuations and their JSON parses in the
        // ~1.5 s after first paint, i.e. during the first thumbnails and the first tap. Fetch the
        // first page and one page ahead; later pages when the grid scrolls toward them, never
        // behind the player (HomeSectionPacer). Debug A/B: setprop debug.arc.lazy_home 0.
        boolean eagerHomeWalk = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                && "0".equals(getDebugSystemProperty("debug.arc.lazy_home"));
        com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.setPacedHomeWalkEnabled(!eagerHomeWalk);
        if (eagerHomeWalk) {
            android.util.Log.w("NetPath", "lazy home walk disabled (debug)");
        }

        // FEED DEPTH (mobile-only): once a row section's section list is done (signed-in Home after
        // ~7 pages, signed-out Home after its one merged page), the end of the grid continues its
        // shelves in turn. It used to continue only the LAST card's shelf, so the feed stopped after
        // a few of its pages (124 cards signed out) - reported as "Home isn't infinite". See
        // ShelfTail. Debug A/B: setprop debug.arc.shelf_tail 0.
        boolean noShelfTail = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                && "0".equals(getDebugSystemProperty("debug.arc.shelf_tail"));
        com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.setShelfTailEnabled(!noShelfTail);
        if (noShelfTail) {
            android.util.Log.w("NetPath", "shelf tail disabled (debug)");
        }

        // FEED LAUNCH (mobile-only, round 3): Splash starts Home's first /browse the moment it
        // decides to open Home, instead of 150-360 ms later from the Browse Activity (see
        // BrowsePresenter.prefetchBootSection). Debug A/B: setprop debug.arc.home_prefetch 0.
        boolean noHomePrefetch = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                && "0".equals(getDebugSystemProperty("debug.arc.home_prefetch"));
        com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter.setBootPrefetchEnabled(!noHomePrefetch);
        if (noHomePrefetch) {
            android.util.Log.w("NetPath", "home boot prefetch disabled (debug)");
        }

        // API COMPRESSION (mobile-only): negotiate brotli for InnerTube JSON (feeds are the big
        // payloads — br is ~15-25% smaller than gzip on them). Upstream flip-flopped `br` four
        // times for TV-box reasons (decompression RAM on 512MB boxes, ByeByeDPI users); neither
        // applies here, and the br decode path (UnzippingInterceptor) has been wired all along.
        // TV never calls this -> TV keeps gzip-only.
        com.liskovsoft.googlecommon.common.helpers.DefaultHeaders.setBrotliEnabled(true);

        // TTFF FIX (mobile-only, click-to-play parallelization): kick the getVideoInfo fetch the instant a
        // video is tapped (PlaybackPresenter.openVideo) so the network round-trip - the single biggest
        // chunk of click-to-play - overlaps the player Activity's bring-up (layout inflation + ExoPlayer
        // construction) instead of running strictly after it. The single-flight below makes the player's
        // own end-of-onCreate fetch reuse this in-flight request rather than issue a second round-trip.
        // Both are off on TV -> TV click-to-play path unchanged.
        PlaybackPresenter.setPrefetchOnOpenEnabled(true);
        YouTubeMediaItemService.setSingleFlightEnabled(true);

        // TTFF FIX (mobile-only, media network): the moment format info arrives - while the player is
        // still inflating / building the manifest - open a throwaway request to the per-video
        // googlevideo host through the SAME Cronet engine ExoPlayer's media path uses, so the
        // DNS + TLS/QUIC handshake is already done when the first real segment request goes out.
        // Covers Home taps (A2 prefetch), related-video taps and queue loads (all format fetches
        // funnel through the same choke point). TV never calls this.
        YouTubeMediaItemService.setPreconnectMediaHost(true);

        // NOTE(perf history): a head-of-stream segment prefetch into the disk cache was tried here
        // and REMOVED - a cold-cache A/B showed no TTFF win (median +339ms WORSE with it on: the
        // starting player bypasses cache spans the prefetcher still holds and re-downloads the same
        // bytes). The screensaver is also absent on mobile entirely: MobileActivity's
        // createScreensaverManager() returns null (no idle dim, no dim overlay in the hierarchy).

        // TTFF FIX (mobile-only, cold-start network): reuse the persisted, extractor-validated app info
        // (playerUrl/clientUrl/visitorData) at cold process start while it's inside the 10h refresh
        // window, instead of re-fetching youtube.com serially inside the FIRST getVideoInfo of every
        // process. Same playerUrl also means the persisted player-JS/nsig extractor cache stays hot, so
        // the two heaviest cold-start fetches skip together. Self-healing (persisted copy is nulled when
        // its playerUrl stops validating). TV never calls this -> TV fetch behavior unchanged.
        AppServiceIntCached.setPersistedAppInfoEnabled(!forceFreshAppInfo);

        // SIGN-IN FIX (mobile-only): on a phone the device-code approval happens in a browser on
        // the SAME device, so the sign-in poll completes while NewTube is backgrounded and the TV
        // flow's follow-up account-picker startActivity is silently blocked by Android 10+
        // background-start rules - the app looked like sign-in did nothing. Skip the picker (the
        // account is auto-selected on token persist) and toast instead; Home refreshes itself via
        // the account-change listener chain. TV keeps the picker.
        YTSignInPresenter.setSilentSuccessEnabled(true);

        // NOTE(audio default): multi-audio (dubbed) videos defaulting to the ORIGINAL track moved
        // into the media3 engine (Media3TrackAdapter.setPreferOriginalAudio, wired by
        // Media3PlayerController) - the legacy TrackSelectorManager flag is gone with that engine.

        // HTTP/2 (mobile-only): set in this class's static initializer - see there.

        // Decoder capability only: do not switch the metadata client or alter account state.
        com.newtube.mobile.player.SabrSourcePreference.initialize(this);

        // TTFF-first product policy: pay native transport and disk-index initialization while
        // launching, on a worker, instead of on the playback Activity's first construction.
        // These are the same synchronized singletons used by real playback; this sends no extra
        // player/media request and owns no Activity, Surface, decoder or playback session.
        com.newtube.mobile.player.PlayerInfrastructureWarmup.start(this);

        // WEB PO-TOKEN WARMUP (mobile-only): initialize WebView/BotGuard at app start so the first
        // web-family /player request does not pay the ~1.5-2.5s cold cost. Tokens remain scoped to
        // Web clients: a BotGuard token cannot attest ANDROID_VR/TV/IOS and must not be appended as
        // a cross-platform media-URL fallback. TV never calls this.
        // Start only AFTER the persisted-app-info and HTTP/2 flags above: its background thread
        // immediately reads AppService.visitorData and can initialize the shared HTTP client.
        // Starting it earlier raced both options, potentially paying a cold app-info fetch and
        // retaining an HTTP/1.1-only connection pool for the entire process.
        // Measurement only: defer this speculative initialization to its existing demand path.
        // VISIONOS/ANDROID_VR also initialize this generator to obtain their existing visitor,
        // even when no token is sent, so disabling eagerness can delay their first /player too.
        // The flag changes no client, visitor source, credential, or request-token policy.
        boolean deferEagerTokenWarmup = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                && "off".equals(getDebugSystemProperty("debug.arc.eager_token_warmup"));
        if (deferEagerTokenWarmup || offlineBenchmark) {
            android.util.Log.d("NetPath", "startup token-warmup deferred (debug; demand initialization retained)");
        } else {
            if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG) {
                android.util.Log.d("NetPath", "startup token-warmup scheduled");
            }
            // NEWTUBE(startup): ...but not before the first screen has drawn. The warmup thread
            // posts the BotGuard WebView construction to the MAIN thread, and at app start that
            // message lands right behind SplashActivity.onCreate - i.e. in front of the next
            // Activity's creation. A Pixel 9 sampling trace of a cold share-link open shows it
            // there: 89 ms of PoTokenWebView init on the main thread between Splash and
            // MobilePlaybackActivity.onCreate; on a launcher start the same message lands somewhere
            // in Home's creation or first frames (not traced). After the first frame it delays
            // neither screen's first draw. VISIONOS/TV only peek the
            // visitor (no WebView), so the common open never waits for it; a web-family fallback
            // (seconds into a ring walk) still finds the generator warm or warming - it starts
            // ~0.1-0.2 s later than before - and demand initialization is unchanged. The 4 s
            // fallback covers processes started without any UI.
            // NEWTUBE(token-warmup): ...and, when an open is in flight (a share-link start, or a tap
            // before the warm-up ran), not before that open's first frame or failure either: on a
            // slow phone the WebView's construction landed on the main thread with the open's
            // answer (Mi 8: answer -> first media request 280 ms beside it, 107 without; netbench
            // r11 analysis, 3.4a). The 4 s fallback from process start still bounds it, and a WEB
            // enrichment that would build the WebView on its own waits with it (see
            // VideoInfoService.setEnrichmentGate). Rollback: debug.arc.token_warmup=frame.
            final boolean holdForOpen = tokenWarmupAfterOpen();
            final java.util.concurrent.atomic.AtomicBoolean warmupStarted =
                    new java.util.concurrent.atomic.AtomicBoolean();
            final java.util.function.Consumer<String> startWarmup = after -> {
                if (warmupStarted.compareAndSet(false, true)) {
                    LaunchMilestones.log("token-warmup start after=" + after);
                    VideoInfoService.warmUpPoTokenGate();
                }
            };
            LaunchMilestones.runAfterFirstFrame(TOKEN_WARMUP_FALLBACK_MS, () -> {
                if (holdForOpen && com.liskovsoft.smartyoutubetv2.common.misc.OpenSettle.isOpenInFlight()) {
                    LaunchMilestones.log("token-warmup hold reason=open");
                    com.liskovsoft.smartyoutubetv2.common.misc.OpenSettle.runWhenSettled(
                            TOKEN_WARMUP_FALLBACK_MS, () -> startWarmup.accept("open"));
                } else {
                    startWarmup.accept("frame");
                }
            });
            if (holdForOpen) {
                // The 4 s fallback, whatever the open does.
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        () -> startWarmup.accept("fallback"), TOKEN_WARMUP_FALLBACK_MS);
                VideoInfoService.setEnrichmentGate(task ->
                        com.liskovsoft.smartyoutubetv2.common.misc.OpenSettle.runWhenSettled(
                                ENRICHMENT_MAX_HOLD_MS, task));
            }
        }

        // POOL EVICTION (mobile-only): with H2 on, every InnerTube call rides ONE connection, and
        // that connection dies silently when the default network is replaced (Wi-Fi -> cellular,
        // handover, VPN up/down). Nothing signals it, so the next call takes a pooled half-open
        // socket and stalls for the full read timeout - and they all stall, together. Drop the pool
        // the moment the default network changes.
        startConnectionPoolEviction();

        // NOTE(in-stream ABR): "Auto" quality mapping to real adaptive selection is native on
        // media3 (a preset becomes maxVideoSize/frameRate constraints under which
        // AdaptiveTrackSelection adapts - see Media3TrackAdapter); the legacy adaptive-presets
        // flag is gone with the vendored engine.

        // NOTE(disk cache): the on-disk media cache lives in the media3 engine
        // (Media3SourceFactory + Media3PlayerCache, its own directory + stable YouTube cache
        // keys). The legacy MobilePlayerCache/ExoMediaSourceFactory pair was deleted with the
        // vendored exoplayer2 engine.

        // TRANSITIONS (mobile-only): all touch activities are singleTop in ONE task (see the
        // stmobile manifest note) so screen switches are in-task and the Android 12+ cross-task
        // system slide never plays. This flag makes every ViewManager launch reuse the existing
        // instance (REORDER_TO_FRONT) - the job singleInstance used to do on TV.
        ViewManager.setReorderToFrontEnabled(true);

        // WATCH-PAGE LOAD (mobile-only): start the metadata/suggestions fetch at onNewVideo, in
        // parallel with the format fetch + engine load, so the watch page (title/counts/related)
        // fills a whole video-load earlier; and drop the TV-style eager row continuations - the
        // touch related list is one self-paging list, so those fired ~9 doomed requests per video
        // that competed with the stream fetch right at open. TV never calls these -> TV unchanged.
        SuggestionsController.setEagerSuggestionsEnabled(true);
        SuggestionsController.setRowContinuationsDisabled(true);
        // RELATED DEPTH (mobile-only): the TV /next answer holds 30 related videos plus a
        // continuation for the next 30 that nothing read, so Up next ended at 30. The last row now
        // carries it, and scrolling to the end of the list loads it (MSC WatchNextGates).
        com.liskovsoft.youtubeapi.next.v2.WatchNextGates.setSuggestionsSectionContinuation(true);

        // FIRST-RUN FIX (mobile-only): run the one-time YouTube session setup (visitor identity,
        // app info, player-JS de-scrambler parse, client probing - ~15-20s on a fresh install) in
        // the background, instead of inside the user's FIRST video tap. Round 2: the fetch itself
        // now waits for the first feed paint (MobileBrowseActivity kicks SessionWarmup.start) so
        // its /player + JS parse never race the launch-critical /browse chain; init() restores
        // the persisted warm flag and arms a 15s fallback for offline/deep-link launches. See
        // SessionWarmup for the locking/caching guarantees. TV never calls this.
        if (!offlineBenchmark) SessionWarmup.init(this);

        // FEED SNAPSHOTS (mobile-only): the grids repaint their last-known content instantly
        // while the presenters refetch (see FeedCache), and since round 2 the last session's
        // feeds also persist to disk so even a COLD start paints cards immediately (display-only
        // until the refetch lands — a disk-restored Video has no live VideoGroup to paginate).
        // Feeds are per-account, so an account switch must drop every snapshot (memory + disk)
        // or the next repaint shows the previous user's feed.
        FeedCache.init(this);
        MediaServiceManager.instance().addAccountListener(account -> FeedCache.clear());
        // Channel avatars of the Home/Subscriptions cards (not per account: no clear on a switch).
        com.newtube.mobile.ui.common.ChannelAvatars.init(this);

        // API PRECONNECT (mobile-only): warm the www.youtube.com TLS/H2 session the instant the
        // process starts. RetrofitOkHttpHelper's InnerTube client is built via newBuilder() off
        // OkHttpManager's base client, so they SHARE one ConnectionPool — a completed handshake
        // here is the connection the first /browse rides, taking DNS+TCP+TLS off the cold-start
        // critical path (the googlevideo preconnect above covers only the media host). It runs
        // on the InnerTube client itself so that client's stale-connection guard sees this
        // connection too (it only observes its own calls).
        Thread preconnect = new Thread(() -> {
            try {
                com.liskovsoft.googlecommon.common.helpers.RetrofitHelper.warmUpApiConnection(
                        "https://www.youtube.com/generate_204");
                android.util.Log.d("NetPath", "preconnected www.youtube.com");
            } catch (Throwable e) {
                android.util.Log.d("NetPath", "www.youtube.com preconnect skipped: " + e.getMessage());
            }
        }, "TubePreconnect");
        preconnect.setDaemon(true);
        if (!offlineBenchmark) preconnect.start();

        // NEWTUBE(downloads): the shared menus offer "Download" only once a handler is installed;
        // the Downloads section reads its cards through the same seam.
        com.newtube.mobile.downloads.DownloadsBridge.install(this);

        ViewManager viewManager = ViewManager.instance(this);

        // Override just the Home + Playback mappings (and the cold-launch root) with
        // the touch screens. Every other View->Activity mapping from
        // MainApplication.setupViewManager() (Search, Channel, AppDialog, SignIn, ...)
        // is left intact for later waves.
        viewManager.register(BrowseView.class, MobileBrowseActivity.class);
        viewManager.register(PlaybackView.class, MobilePlaybackActivity.class, MobileBrowseActivity.class);
        viewManager.register(AppDialogView.class, MobileAppDialogActivity.class, MobileBrowseActivity.class);

        // Wave 4a: list/channel destinations (e.g. tapping a MIX/CHART/playlist on Home, or
        // "Open channel" from a context menu) - re-point the ChannelUploads/Channel mappings at
        // the touch screens, otherwise they'd still resolve to the inherited Leanback Activities.
        viewManager.register(ChannelUploadsView.class, MobileChannelUploadsActivity.class, MobileBrowseActivity.class);
        viewManager.register(ChannelView.class, MobileChannelActivity.class, MobileBrowseActivity.class);

        // Wave 4b: touch Search screen. Re-point the SearchView mapping (parent = Home) at the
        // touch MobileSearchActivity, otherwise SearchPresenter.startSearch() / the Home search
        // icon would still launch the Leanback SearchTagsActivity on a touch phone.
        viewManager.register(SearchView.class, MobileSearchActivity.class, MobileBrowseActivity.class);

        // Wave 5: touch device-code sign-in screen (ARCHITECTURE.md section 7). Re-point the
        // SignInView mapping (parent = Home, mirroring TV's
        // SignInView -> SignInActivity, parent BrowseActivity) at the touch MobileSignInActivity,
        // otherwise Settings -> Accounts -> "Sign in" (which calls YTSignInPresenter.start() ->
        // ViewManager.startView(SignInView.class)) would still launch the Leanback GuidedStep
        // SignInActivity on a touch phone. The auth backend (YTSignInPresenter / SignInService /
        // token storage) is reused unchanged - only the View is re-skinned.
        viewManager.register(SignInView.class, MobileSignInActivity.class, MobileBrowseActivity.class);

        // Parity gaps: re-point the two remaining inherited Leanback screens at touch equivalents.
        //  * WebBrowserView (About / SponsorBlock / DeArrow "open link"): the TV WebBrowserActivity
        //    shows an in-app QR web page; MobileWebBrowserActivity hands the URL to the device browser.
        //  * AddDeviceView (Settings -> Remote control pairing): the TV AddDeviceActivity is a
        //    GuidedStep; MobileAddDeviceActivity is a touch pairing-code screen.
        viewManager.register(WebBrowserView.class, MobileWebBrowserActivity.class, MobileBrowseActivity.class);
        viewManager.register(AddDeviceView.class, MobileAddDeviceActivity.class, MobileBrowseActivity.class);

        // Phone Settings (issue #2): opened directly, not through a presenter's view; the mapping
        // only gives it Home as its parent - addTop() of a screen with no parent mapping clears
        // ViewManager's stack, and Back from Settings then left the app.
        viewManager.register(MobileSettingsActivity.class, MobileSettingsActivity.class, MobileBrowseActivity.class);

        viewManager.setRoot(MobileBrowseActivity.class);
    }

    /**
     * Evict the shared OkHttp connection pool whenever the DEFAULT NETWORK IS REPLACED.
     *
     * <p>Deliberately a SECOND callback rather than a hook inside {@link NetworkDiagnostics}: that
     * class is a read-only forensic logger with no listener seam, and the two concerns have
     * different lifetimes (diagnostics logs every capability change; this one must fire only on a
     * genuine replacement). A default-network callback is cheap - the platform already fans these
     * out to every registrant - so the duplication costs nothing measurable.
     *
     * <p>The FIRST {@code onAvailable} is skipped on purpose: it is the platform replaying the
     * network we are already on, and evicting there would discard the app-start preconnect (the
     * warmed www.youtube.com H2 connection the first /browse is meant to ride).
     */
    private void startConnectionPoolEviction() {
        ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (manager == null) {
            return;
        }

        try {
            manager.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                private Network mCurrent;
                private boolean mSeenFirst;

                @Override
                public void onAvailable(Network network) {
                    boolean replaced;
                    synchronized (this) {
                        replaced = mSeenFirst && !network.equals(mCurrent);
                        mSeenFirst = true;
                        mCurrent = network;
                    }

                    if (replaced) {
                        android.util.Log.d("NetPath",
                                "network-replaced net=" + network.hashCode() + " evicting okhttp pool");
                        OkHttpManager.evictConnections();
                    }
                }

                @Override
                public void onLost(Network network) {
                    // Forget the baseline so whatever becomes default next counts as a replacement:
                    // after a full loss every pooled socket is dead regardless of which network returns.
                    synchronized (this) {
                        if (network.equals(mCurrent)) {
                            mCurrent = null;
                        }
                    }
                }
            });
        } catch (RuntimeException e) {
            android.util.Log.w("NetPath", "pool-eviction monitor failed: " + e);
        }
    }

    /**
     * The retained signature-solver V8 runtime is the one sizeable native allocation this app holds
     * purely as a cache, so hand it back the moment the system asks for memory. It is rebuilt lazily
     * on the next video open (costing that one open what every open used to cost).
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);

        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            if (level != TRIM_MEMORY_UI_HIDDEN) {
                SessionWarmup.onMemoryPressure();
            }
            VideoInfoService.releaseSigRuntime();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();

        SessionWarmup.onMemoryPressure();
        VideoInfoService.releaseSigRuntime();
    }

    /**
     * Hidden API access is confined to debug A/B knobs (callers check BuildConfig.DEBUG) and
     * degrades to unset.
     */
    /**
     * NEWTUBE(token-warmup): {@link #TOKEN_WARMUP_AFTER_OPEN}, or debug.arc.token_warmup in debug and
     * benchmark builds ("frame": after the first screen's frame, v20; "open": after the open).
     */
    private static boolean tokenWarmupAfterOpen() {
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG
                || com.liskovsoft.smartyoutubetv2.tv.BuildConfig.BENCHMARK) {
            String mode = getDebugSystemProperty("debug.arc.token_warmup");
            if ("frame".equals(mode)) {
                android.util.Log.w("NetPath", "token warm-up after the first screen's frame (debug)");
                return false;
            }
            if ("open".equals(mode)) {
                return true;
            }
        }
        return TOKEN_WARMUP_AFTER_OPEN;
    }

    public static String getDebugSystemProperty(String key) {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            String value = (String) properties.getMethod("get", String.class, String.class)
                    .invoke(null, key, "");
            return value != null ? value.trim() : "";
        } catch (Exception e) {
            return "";
        }
    }
}
