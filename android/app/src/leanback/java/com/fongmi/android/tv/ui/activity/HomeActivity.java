package com.fongmi.android.tv.ui.activity;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Func;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.ActivityHomeBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.CastEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.CustomRowPresenter;
import com.fongmi.android.tv.ui.custom.CustomSelector;
import com.fongmi.android.tv.ui.dialog.ObsidianDialog;
import com.fongmi.android.tv.ui.presenter.FuncPresenter;
import com.fongmi.android.tv.ui.presenter.HeaderPresenter;
import com.fongmi.android.tv.ui.presenter.HistoryPresenter;
import com.fongmi.android.tv.ui.presenter.FooterPresenter;
import com.fongmi.android.tv.ui.presenter.ProgressPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.AppExit;
import com.fongmi.android.tv.utils.AutoSourceManager;
import com.fongmi.android.tv.utils.CategoryTree;
import com.fongmi.android.tv.utils.CinemaTheme;
import com.fongmi.android.tv.utils.Clock;
import com.fongmi.android.tv.utils.CloudDriveManager;
import com.fongmi.android.tv.utils.DiagLogUploader;
import com.fongmi.android.tv.utils.DisplayTextCleaner;
import com.fongmi.android.tv.utils.DrawerNav;
import com.fongmi.android.tv.utils.DoubanMetadataHelper;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.FilterDrawer;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.KeyUtil;
import com.fongmi.android.tv.utils.LoadStatus;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PosterWall;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.SiteHealth;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.crawler.Spider;
import com.github.catvod.net.OkHttp;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.collect.Lists;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class HomeActivity extends BaseActivity implements VodPresenter.OnClickListener, FuncPresenter.OnClickListener, HistoryPresenter.OnClickListener {

    private static final Pattern PERCENT_PATTERN = Pattern.compile("(\\d{1,3})%");
    private static final Pattern GO_PATTERN = Pattern.compile("(?i)(?<![a-z])go(?![a-z]).*(%|服务|下载|启动|响应|线程)|(下载|启动|等待).*(?<![a-z])go(?![a-z])", Pattern.DOTALL);
    /** 自动换站源时每个最多等多久、最多换几个，避免一直停在加载中 */
    private static final long TIMEOUT_AUTO = 12_000L;
    private static final int MAX_AUTO_SITES = 4;
    private static final String TYPE_HISTORY = "__HISTORY__";
    public static volatile String sReturnSiteKey = "";

    private ActivityHomeBinding mBinding;
    private ArrayObjectAdapter mHistoryAdapter;
    private HistoryPresenter mPresenter;
    private ArrayObjectAdapter mAdapter;
    private SiteViewModel mViewModel;
    private boolean loading;
    private Result mResult;
    private List<Class> mHomeTypes = new ArrayList<>();
    private CategoryTree mTree = new CategoryTree(new ArrayList<>());
    private PosterWall mWall;
    private java.util.Map<String, List<Filter>> mHomeFilters = new HashMap<>();
    private final HashMap<String, HashMap<String, String>> mExtends = new HashMap<>(); // 每个分类已选的筛选条件
    private final List<Folder> mFolders = new ArrayList<>(); // 逐层打开的文件夹
    private String mSubTop = ""; // 小类一行当前属于哪个大类
    private boolean mAutoSub = false; // 大类没内容时是否自动打开第一个小类
    private boolean mFocusContent = false; // 内容出来后把焦点放到第一张海报
    private List<History> mCachedHistory = new ArrayList<>();
    private String mSelectedTypeId = "";
    private boolean mHasHomeRecommend = true;
    private boolean mSiteHasContent = false; // 当前站点本次进入后是否已成功加载过内容
    private boolean mRenderedHistoryTab = false;
    private int mEmptySiteRetries = 0;
    private int mCategoryTries = 0;
    private long mSiteTimeout = Constant.TIMEOUT_VOD;
    private boolean mShowHiddenSites = false;
    private boolean mOverlaySweeping = false;
    private final Runnable mHealthStarter = this::startHealthCheck;
    private Clock mClock;
    private int mOverlaySweepCount = 0;
    private int mAppliedThemeId = -1;
    private boolean mKeepDrawerOpen = false;
    private FilterDrawer mFilterDrawer;
    private boolean mFilterDrawerOpen = false;
    private boolean mFilterChanged = false; // 这次打开抽屉后是否改过条件
    private boolean mLoadFailed = false; // 当前分类上次没加载出来，再按一次是重试
    private boolean mFirstPostersLogged = false;
    private final HashMap<String, Result> mCategoryCache = new HashMap<>();
    private final HashMap<String, Long> mCategoryCacheTime = new HashMap<>();
    private static final long CATEGORY_CACHE_TTL_MS = 5 * 60 * 1000L;

    // Drawer states & remote focus restoration
    private DrawerNav mDrawerNav;
    private boolean mLeftDrawerOpen = false;
    private boolean mLeftTabSites = true; // true = 站源列表 (right tab), false = 数据源节点 (left tab)
    private boolean mRightDrawerOpen = false;
    private boolean mHistoryDrawerOpen = false;
    private View mLastFocusedBeforeDrawer;
    private Vod mDetailVod;
    private int mDetailRequestToken = 0;
    private boolean mHeaderVisible = true;
    private View mLastHeaderFocus;
    private android.animation.ValueAnimator mHeaderAnim;
    private int mHeaderTargetHeight = 0;

    private static class Folder {

        private final String id;
        private final String name;
        private final PosterWall.State state;

        private Folder(String id, String name, PosterWall.State state) {
            this.id = id;
            this.name = name;
            this.state = state;
        }
    }

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityHomeBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        checkAction(intent);
    }

    @Override
    protected void initView() {
        mClock = Clock.create(mBinding.clock).format("HH:mm");
        Updater.get().start(this, false);
        mResult = Result.empty();
        Server.get().start();
        App.execute(CloudDriveManager::syncAllToFiles);
        App.execute(Keep::migrateLegacyKeys);
        applyCurrentTheme();
        installSpiderOverlayInterceptor();
        DiagLogUploader.trace("HomeActivity.initView");
        DiagLogUploader.uploadPendingCrashIfAny();
        setRecyclerView();
        setViewModel();
        setAdapter();
        showLoading();
        LoadStatus.beginNode("", "正在准备片源");
        initConfig();
    }

    @Override
    protected void initEvent() {
        // Unified Left Source/Node Drawer trigger (Pure Remote D-Pad: BACK closes drawer, no close X button!)
        mBinding.btnSourceDrawer.setOnClickListener(v -> openLeftDrawer(true));
        mDrawerNav = new DrawerNav(mBinding.leftDrawerPanel, mBinding.tabDrawerNodes, mBinding.tabDrawerSites,
                mBinding.leftDrawerList, () -> mLeftTabSites, this::switchLeftTab).alwaysEnter();
        mBinding.leftDrawerOverlay.setOnClickListener(v -> closeLeftDrawer());
        mBinding.tabDrawerSites.setOnClickListener(v -> switchLeftTab(true));
        mBinding.tabDrawerNodes.setOnClickListener(v -> switchLeftTab(false));
        mBinding.btnDrawerSync.setOnClickListener(v -> syncRemoteSources(false));
        mBinding.btnDrawerAutoBest.setOnClickListener(v -> {
            AutoSourceManager.clearPinnedDefault();
            Notify.show("已恢复自动优选模式");
            renderLeftDrawerContent();
            syncRemoteSources(true);
        });

        // Right Movie Detail Drawer actions (Pure Remote D-Pad: BACK closes drawer, no close X button!)
        mBinding.rightDrawerOverlay.setOnClickListener(v -> closeRightDrawer());
        mBinding.btnDetailPlay.setOnClickListener(v -> playCurrentDetailVod());
        mBinding.btnDetailKeep.setOnClickListener(v -> toggleCurrentDetailKeep());

        // Right Watch History Drawer actions (Pure Remote D-Pad: BACK closes drawer)
        mBinding.historyDrawerOverlay.setOnClickListener(v -> closeHistoryDrawer());
        mBinding.btnClearAllHistory.setOnClickListener(v -> {
            clearHistory();
            Notify.show("已清空观看历史");
        });

        // Right Keep / Favorite Drawer actions (Pure Remote D-Pad: BACK closes drawer)
        mBinding.keepDrawerOverlay.setOnClickListener(v -> closeKeepDrawer());
        mBinding.btnClearAllKeep.setOnClickListener(v -> {
            App.execute(() -> {
                Keep.deleteAll();
                App.post(this::refreshKeepDrawer);
            });
            Notify.show("已清空收藏");
        });

        // Top-right 5 global actions
        mBinding.btnNavSearch.setOnClickListener(v -> SearchActivity.start(this));
        mBinding.btnNavLive.setOnClickListener(v -> LiveActivity.start(this));
        mBinding.btnNavHistory.setOnClickListener(v -> openHistoryDrawer());
        mBinding.btnNavKeep.setOnClickListener(v -> openKeepDrawer());
        mBinding.btnNavSetting.setOnClickListener(v -> SettingActivity.start(this));

        mBinding.filterDrawerOverlay.setOnClickListener(v -> closeFilterDrawer());
        mFilterDrawer = new FilterDrawer(mBinding.filterGroups, mBinding.filterOptions, new FilterDrawer.Listener() {
            @Override
            public void onSelect(Filter filter, String value) {
                onFilterSelect(filter, value);
            }

            @Override
            public void onClear() {
                onFilterClear();
            }
        });

        // Standard RecyclerView scroll listener: clears sticky focus on touch drag -> 100% ZERO snap-back!
        mBinding.recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    if (mPresenter != null && mPresenter.isDelete()) setHistoryDelete(false);
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) App.post(() -> loadMore(false));
            }
        });

        // Immersive HeaderBar: auto-hide when browsing poster wall, reveal when returning to header
        mBinding.homeRoot.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (isFinishing() || isDestroyed() || newFocus == null) return;
            if (isDrawerOpen()) return;
            if (isDescendantOf(newFocus, mBinding.recycler)) {
                setHeaderVisible(false);
                if (mWall.isNearEnd(newFocus)) App.post(() -> loadMore(false));
            } else if (isDescendantOf(newFocus, mBinding.toolbar)) {
                mLastHeaderFocus = newFocus;
                setHeaderVisible(true);
            }
        });
    }

    private void setHeaderVisible(boolean visible) {
        if (mHeaderVisible == visible) return;
        mHeaderVisible = visible;
        if (mHeaderTargetHeight <= 0) {
            int measured = mBinding.toolbar.getHeight();
            mHeaderTargetHeight = measured > 0 ? measured : ResUtil.dp2px(56);
        }
        if (mHeaderAnim != null && mHeaderAnim.isRunning()) mHeaderAnim.cancel();
        int startH = mBinding.toolbar.getVisibility() == View.VISIBLE
                ? (mBinding.toolbar.getLayoutParams().height > 0 ? mBinding.toolbar.getLayoutParams().height : mHeaderTargetHeight)
                : 0;
        int endH = visible ? mHeaderTargetHeight : 0;
        if (visible) {
            mBinding.toolbar.setVisibility(View.VISIBLE);
            mBinding.toolbarDivider.setVisibility(View.VISIBLE);
        }
        mHeaderAnim = android.animation.ValueAnimator.ofInt(startH, endH);
        mHeaderAnim.setDuration(160);
        mHeaderAnim.addUpdateListener(anim -> {
            int h = (int) anim.getAnimatedValue();
            android.view.ViewGroup.LayoutParams lp = mBinding.toolbar.getLayoutParams();
            lp.height = h;
            mBinding.toolbar.setLayoutParams(lp);
            float frac = mHeaderTargetHeight > 0 ? Math.max(0f, Math.min(1f, h / (float) mHeaderTargetHeight)) : (visible ? 1f : 0f);
            mBinding.toolbar.setAlpha(frac);
        });
        mHeaderAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!mHeaderVisible) {
                    mBinding.toolbar.setVisibility(View.GONE);
                    mBinding.toolbarDivider.setVisibility(View.GONE);
                } else {
                    mBinding.toolbar.setAlpha(1f);
                }
            }
        });
        mHeaderAnim.start();
    }

    private void revealHeaderAndFocus() {
        setHeaderVisible(true);
        View target = (mLastHeaderFocus != null && mLastHeaderFocus.isAttachedToWindow())
                ? mLastHeaderFocus : mBinding.btnSourceDrawer;
        target.post(target::requestFocus);
    }

    private boolean focusActiveCategoryTab() {
        if (mBinding.categoryScroll.getVisibility() != View.VISIBLE || mBinding.categoryContainer.getChildCount() == 0) {
            return false;
        }
        View target = null;
        for (int i = 0; i < mBinding.categoryContainer.getChildCount(); i++) {
            View child = mBinding.categoryContainer.getChildAt(i);
            if (mTree.getTop(mSelectedTypeId).equals(child.getTag())) {
                target = child;
                break;
            }
        }
        if (target == null) target = mBinding.categoryContainer.getChildAt(0);
        if (target != null) {
            target.requestFocus();
            return true;
        }
        return false;
    }

    // ==================== LIVE 5-THEME CINEMA ENGINE ====================

    private void applyCurrentTheme() {
        mAppliedThemeId = CinemaTheme.getThemeId();
        CinemaTheme.Palette p = CinemaTheme.current();

        mBinding.homeRoot.setBackground(CinemaTheme.canvasBg());
        if (getWindow() != null) getWindow().setBackgroundDrawable(CinemaTheme.canvasBg());

        // Top Bar (muted default color matching Category Tabs)
        CinemaTheme.styleHeaderNav(mBinding.btnSourceDrawer);
        CinemaTheme.styleHeaderNav(mBinding.btnNavSearch);
        CinemaTheme.styleHeaderNav(mBinding.btnNavLive);
        CinemaTheme.styleHeaderNav(mBinding.btnNavHistory);
        CinemaTheme.styleHeaderNav(mBinding.btnNavKeep);
        CinemaTheme.styleHeaderNav(mBinding.btnNavSetting);
        mBinding.clock.setTextColor(p.textDim);
        mBinding.toolbarDivider.setBackgroundColor(p.hairline);
        mBinding.categoryDivider.setBackgroundColor(p.hairline);

        // Left Source & Node Drawer
        mBinding.leftDrawerPanel.setBackground(CinemaTheme.drawerPanelBg());
        mBinding.tvLeftDrawerSub.setTextColor(p.textMuted);
        mBinding.tvLeftDrawerUpdated.setTextColor(p.textDim);
        mBinding.tabDrawerNodes.setBackground(CinemaTheme.drawerItemBg());
        mBinding.tabDrawerNodes.setTextColor(CinemaTheme.tabTextColors());
        mBinding.tabDrawerSites.setBackground(CinemaTheme.drawerItemBg());
        mBinding.tabDrawerSites.setTextColor(CinemaTheme.tabTextColors());
        CinemaTheme.styleButtonOrNav(mBinding.btnDrawerSync, true);
        CinemaTheme.styleButtonOrNav(mBinding.btnDrawerAutoBest, true);

        // Right Film Sheet Drawer
        mBinding.rightDrawerPanel.setBackground(CinemaTheme.drawerPanelBg());
        mBinding.detailFade.setBackground(CinemaTheme.detailFadeBg());
        mBinding.detailTitle.setTextColor(p.text);
        mBinding.detailMeta.setTextColor(p.textMuted);
        mBinding.detailBadge.setTextColor(p.accent);
        mBinding.detailSiteBadge.setTextColor(p.textDim);
        mBinding.detailDirector.setTextColor(p.textMuted);
        mBinding.detailActors.setTextColor(p.textMuted);
        mBinding.detailSynopsis.setTextColor(p.text);
        CinemaTheme.styleButtonOrNav(mBinding.btnDetailPlay, true);
        CinemaTheme.styleButtonOrNav(mBinding.btnDetailKeep, true);

        // Right Watch History Drawer
        mBinding.historyDrawerPanel.setBackground(CinemaTheme.drawerPanelBg());
        CinemaTheme.styleButtonOrNav(mBinding.btnClearAllHistory, false);

        // Right Keep Drawer
        mBinding.keepDrawerPanel.setBackground(CinemaTheme.drawerPanelBg());
        CinemaTheme.styleButtonOrNav(mBinding.btnClearAllKeep, false);

        mBinding.filterDrawerPanel.setBackground(CinemaTheme.drawerPanelBg());
        mBinding.filterDrawerStatus.setTextColor(p.textMuted);
        for (int i = 0; i < mBinding.subCategoryContainer.getChildCount(); i++) {
            TextView tab = (TextView) mBinding.subCategoryContainer.getChildAt(i);
            tab.setBackground(CinemaTheme.ghostBtnBg());
            tab.setTextColor(CinemaTheme.tabTextColors());
        }

        // Re-theme existing category tabs in place without losing focus
        for (int i = 0; i < mBinding.categoryContainer.getChildCount(); i++) {
            View tab = mBinding.categoryContainer.getChildAt(i);
            tab.setBackground(CinemaTheme.ghostBtnBg());
            if (tab instanceof TextView) {
                ((TextView) tab).setTextColor(CinemaTheme.tabTextColors());
            }
        }

        // Re-bind poster cards so focus ring & score accent update immediately
        if (mAdapter != null && mAdapter.size() > 0) {
            mAdapter.notifyArrayItemRangeChanged(0, mAdapter.size());
        }
    }

    // ==================== TINY BACKGROUND STATUS PILL & SPIDER OVERLAY INTERCEPTOR ====================

    private void showBgStatus(String text) {
        App.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            mBinding.bgStatusText.setText(text);
            if (mBinding.bgStatusPill.getVisibility() != View.VISIBLE) {
                mBinding.bgStatusPill.setVisibility(View.VISIBLE);
            }
        });
    }

    private void hideBgStatus() {
        App.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            mBinding.bgStatusPill.setVisibility(View.GONE);
        });
    }

    /**
     * Intercept intrusive full-width progress banners injected into DecorView OR android.R.id.content
     * by third-party spider jars (e.g. "等待 Go 服务响应 96%" / "正在下载 GO 多线程 50%"),
     * hide the ugly top bar completely, and mirror a quiet small caption at bottom-right.
     */
    private void installSpiderOverlayInterceptor() {
        View decor = getWindow() != null ? getWindow().getDecorView() : null;
        if (!(decor instanceof ViewGroup)) return;
        ViewGroup decorGroup = (ViewGroup) decor;
        attachOverlayWatcher(decorGroup);
        View content = decor.findViewById(android.R.id.content);
        if (content instanceof ViewGroup) {
            attachOverlayWatcher((ViewGroup) content);
        }
        restartOverlaySweep();
    }

    private void restartOverlaySweep() {
        mOverlaySweepCount = 0;
        if (mOverlaySweeping) return;
        mOverlaySweeping = true;
        scheduleOverlaySweep();
    }

    private void attachOverlayWatcher(ViewGroup container) {
        container.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                inspectInjectedOverlay(child);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
            }
        });
    }

    private void scheduleOverlaySweep() {
        // 后台检测站源时插件也可能弹出下载横幅，检测期间持续拦截
        if (mOverlaySweepCount >= 80 && !SiteHealth.isRunning()) {
            mOverlaySweeping = false;
            return;
        }
        mOverlaySweepCount++;
        App.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            sweepGroupForInjectedOverlays(getWindow() != null ? getWindow().getDecorView() : null);
            View content = getWindow() != null ? getWindow().getDecorView().findViewById(android.R.id.content) : null;
            sweepGroupForInjectedOverlays(content);
            sweepWindowManagerOverlays();
            scheduleOverlaySweep();
        }, 550);
    }

    /**
     * Also catch separate floating top windows (PopupWindow / Dialog / WindowManager.addView)
     * created by third-party Go spider jars (e.g. "正在下载 Go 多线程 50%").
     * Strictly checks explicit Go/download banner text so normal user dialogs & QR popups are NEVER touched.
     */
    private void sweepWindowManagerOverlays() {
        try {
            java.lang.Class<?> wmgClass = java.lang.Class.forName("android.view.WindowManagerGlobal");
            Object wmg = wmgClass.getMethod("getInstance").invoke(null);
            java.lang.reflect.Field viewsField = wmgClass.getDeclaredField("mViews");
            viewsField.setAccessible(true);
            Object viewsObj = viewsField.get(wmg);
            if (!(viewsObj instanceof List)) return;
            View ownDecor = getWindow() != null ? getWindow().getDecorView() : null;
            List<?> views = new ArrayList<>((List<?>) viewsObj);
            for (Object obj : views) {
                if (!(obj instanceof View)) continue;
                View winRoot = (View) obj;
                if (winRoot == ownDecor || isOwnAppView(winRoot) || hasOwnResourceId(winRoot)) continue;
                String summary = extractOverlayDownloadText(winRoot);
                if (summary != null) {
                    winRoot.setTag(R.id.bgStatusPill, Boolean.TRUE);
                    winRoot.setAlpha(0f);
                    winRoot.setVisibility(View.GONE);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void sweepGroupForInjectedOverlays(View root) {
        if (!(root instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) root;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (isOwnAppView(child)) continue;
            if (!Boolean.TRUE.equals(child.getTag(R.id.bgStatusPill))) {
                inspectInjectedOverlay(child);
            }
        }
    }

    private boolean isOwnAppView(View child) {
        if (child == null) return true;
        // CRITICAL: Never touch our own root OR any ancestor containing our root (such as DecorView's LinearLayout)!
        if (child == mBinding.getRoot() || isDescendantOf(mBinding.getRoot(), child)) return true;
        int id = child.getId();
        return id == android.R.id.content
                || id == android.R.id.statusBarBackground
                || id == android.R.id.navigationBarBackground
                || id == R.id.homeRoot;
    }

    /** 本应用的页面和弹窗都含有自身资源 ID（0x7f 开头），第三方爬虫注入的窗口没有 */
    private boolean hasOwnResourceId(View view) {
        if ((view.getId() >>> 24) == 0x7f) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (hasOwnResourceId(group.getChildAt(i))) return true;
        return false;
    }

    private void inspectInjectedOverlay(View child) {
        if (isOwnAppView(child)) return;
        App.post(() -> {
            if (isFinishing() || isDestroyed() || isOwnAppView(child)) return;
            String summary = extractOverlayDownloadText(child);
            if (summary != null) {
                child.setTag(R.id.bgStatusPill, Boolean.TRUE);
                child.setVisibility(View.GONE);
                pollInjectedOverlay(child);
            }
        }, 80);
    }

    private void pollInjectedOverlay(View child) {
        App.post(() -> {
            if (isFinishing() || isDestroyed() || child.getParent() == null || isOwnAppView(child)) return;
            if (child.getVisibility() != View.GONE) child.setVisibility(View.GONE);
            String summary = extractOverlayDownloadText(child);
            if (summary != null) {
                pollInjectedOverlay(child);
            }
        }, 350);
    }

    private String extractOverlayDownloadText(View root) {
        if (root == null || isOwnAppView(root)) return null;
        StringBuilder sb = new StringBuilder();
        if (root instanceof ViewGroup) {
            collectTextsAndProgress((ViewGroup) root, sb);
        } else if (root instanceof TextView) {
            CharSequence cs = ((TextView) root).getText();
            if (cs != null) sb.append(cs);
        }
        String text = sb.toString();
        if (TextUtils.isEmpty(text)) return null;
        boolean isSpiderBanner = GO_PATTERN.matcher(text).find()
                || text.contains("服务响应")
                || text.contains("正在下载")
                || text.contains("多线程")
                || text.contains("正在启动")
                || text.contains("正在解压");
        if (isSpiderBanner) {
            Matcher m = PERCENT_PATTERN.matcher(text);
            if (m.find()) return "正在初始化组件 " + m.group(1) + "%";
            return "正在初始化组件...";
        }
        return null;
    }

    private boolean collectTextsAndProgress(ViewGroup group, StringBuilder sb) {
        boolean hasProgress = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            if (c instanceof ProgressBar) {
                hasProgress = true;
                ProgressBar pb = (ProgressBar) c;
                if (pb.getMax() > 0 && pb.getProgress() > 0) {
                    int pct = Math.min(100, pb.getProgress() * 100 / pb.getMax());
                    sb.append(" ").append(pct).append("%");
                }
            } else if (c instanceof TextView) {
                CharSequence cs = ((TextView) c).getText();
                if (cs != null) sb.append(" ").append(cs);
            } else if (c instanceof ViewGroup) {
                if (collectTextsAndProgress((ViewGroup) c, sb)) hasProgress = true;
            }
        }
        return hasProgress;
    }

    // ==================== LEFT SLIDE-IN SOURCE & NODE DRAWER (1B) ====================

    private boolean isDrawerOpen() {
        return mLeftDrawerOpen || mRightDrawerOpen || mHistoryDrawerOpen || mKeepDrawerOpen || mFilterDrawerOpen;
    }

    private void lockMainCanvasFocus(boolean lock) {
        mBinding.mainCanvas.setDescendantFocusability(
                lock ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    private void rememberFocusBeforeDrawer() {
        // 从一个抽屉直接切到另一个时，保留最初在主界面的焦点
        if (mLastFocusedBeforeDrawer == null) mLastFocusedBeforeDrawer = getCurrentFocus();
    }

    private void restoreFocusAfterDrawer() {
        // 已切换到另一个抽屉时，不能把焦点抢回主界面
        if (isDrawerOpen()) return;
        lockMainCanvasFocus(false);
        if (mLastFocusedBeforeDrawer != null && mLastFocusedBeforeDrawer.isAttachedToWindow()) {
            mLastFocusedBeforeDrawer.requestFocus();
        } else {
            mBinding.recycler.requestFocus();
        }
        mLastFocusedBeforeDrawer = null;
    }

    private void openLeftDrawer(boolean showSitesFirst) {
        if (mRightDrawerOpen) closeRightDrawer();
        if (mHistoryDrawerOpen) closeHistoryDrawer();
        if (mKeepDrawerOpen) closeKeepDrawer();
        closeFilterDrawer();
        rememberFocusBeforeDrawer();
        lockMainCanvasFocus(true);
        mLeftTabSites = showSitesFirst;
        mShowHiddenSites = false;
        mLeftDrawerOpen = true;
        renderLeftDrawerContent();
        mBinding.leftDrawerOverlay.setVisibility(View.VISIBLE);
        mBinding.leftDrawerOverlay.setAlpha(0f);
        mBinding.leftDrawerOverlay.animate().alpha(1f).setDuration(190).start();
        mBinding.leftDrawerPanel.post(() -> {
            float w = mBinding.leftDrawerPanel.getWidth();
            if (w <= 0) w = ResUtil.dp2px(352);
            mBinding.leftDrawerPanel.setTranslationX(-w);
            mBinding.leftDrawerPanel.animate()
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            if (mLeftTabSites) mBinding.tabDrawerSites.requestFocus();
            else mBinding.tabDrawerNodes.requestFocus();
            mDrawerNav.enterCurrent();
        });
    }

    private void closeLeftDrawer() {
        if (!mLeftDrawerOpen) return;
        mLeftDrawerOpen = false;
        float w = mBinding.leftDrawerPanel.getWidth();
        if (w <= 0) w = ResUtil.dp2px(352);
        mBinding.leftDrawerPanel.animate()
                .translationX(-w)
                .setDuration(170)
                .start();
        mBinding.leftDrawerOverlay.animate()
                .alpha(0f)
                .setDuration(170)
                .withEndAction(() -> {
                    mBinding.leftDrawerOverlay.setVisibility(View.GONE);
                    restoreFocusAfterDrawer();
                })
                .start();
    }

    private void switchLeftTab(boolean showSites) {
        if (mLeftTabSites == showSites) return;
        mLeftTabSites = showSites;
        renderLeftDrawerContent();
    }

    private void renderLeftDrawerContent() {
        mBinding.tabDrawerSites.setSelected(mLeftTabSites);
        mBinding.tabDrawerNodes.setSelected(!mLeftTabSites);
        mBinding.nodeActionsBar.setVisibility(mLeftTabSites ? View.GONE : View.VISIBLE);

        String curNodeName = DisplayTextCleaner.cleanName(
                VodConfig.getDesc().replace("[海外直连]", "").replace("[仅国内]", "").trim());
        mBinding.tvLeftDrawerSub.setText(TextUtils.isEmpty(curNodeName) ? "当前节点：未连接" : curNodeName);
        updateDrawerStatusLine();

        mBinding.tvLeftDrawerHint.setText(mLeftTabSites ? "↑↓ 选择 · ←→ 切换标签 · 返回键关闭" : "↑↓ 选择 · ←→ 切换标签 · 长按确认设为默认");
        boolean autoMode = TextUtils.isEmpty(AutoSourceManager.getPinnedDefaultUrl());
        mBinding.tvAutoBestLabel.setText(autoMode ? "自动优选 · 开" : "恢复自动优选");

        if (mLeftTabSites) {
            renderDrawerSites();
        } else {
            renderDrawerNodes();
        }
    }

    /** 站源标签下显示后台检测进度，节点标签下显示上次同步时间 */
    private void updateDrawerStatusLine() {
        String text = "上次更新：" + AutoSourceManager.getLastSyncTimeFormatted();
        if (mLeftTabSites) {
            String progress = SiteHealth.getProgress();
            int ok = SiteHealth.getOkCount(VodConfig.getUrl());
            if (!progress.isEmpty()) text = "后台检测站源中 " + progress + "，没内容的会自动隐藏";
            else if (ok > 0) text = "检测完成，" + ok + " 个站源有内容";
        }
        mBinding.tvLeftDrawerUpdated.setText(text);
    }

    private void onHealthChanged() {
        if (isFinishing() || isDestroyed() || !mLeftDrawerOpen) return;
        // 只更新文字，不重排列表，避免打断正在进行的选择
        updateDrawerStatusLine();
    }

    private void startHealthCheck() {
        if (isFinishing() || isDestroyed() || SiteHealth.isRunning()) return;
        SiteHealth.start(VodConfig.getUrl(), new ArrayList<>(VodConfig.get().getSites()), this::onHealthChanged);
        if (SiteHealth.isRunning()) restartOverlaySweep();
    }

    private void renderDrawerSites() {
        mDrawerNav.beginRender();
        mBinding.leftDrawerList.removeAllViews();
        List<Site> allSites = VodConfig.get().getSites();
        if (allSites == null || allSites.isEmpty()) {
            addDrawerEmptyHint("当前节点暂无站源，请切到「数据源节点」同步");
            mDrawerNav.endRender();
            return;
        }
        String nodeUrl = VodConfig.getUrl();
        Site active = getHome();
        List<Site> cleanSites = new ArrayList<>();
        int hidden = 0;
        for (Site s : allSites) {
            if (DisplayTextCleaner.isJunkSite(s)) continue;
            // Keep Magnet/P2P sites visible (labeled with P2P / 磁力 badge)!
            if (SiteHealth.isHidden(nodeUrl, s) && !s.equals(active)) {
                hidden++;
                if (!mShowHiddenSites) continue;
            }
            cleanSites.add(s);
        }
        if (cleanSites.isEmpty() && hidden == 0) cleanSites = new ArrayList<>(allSites);

        for (Site site : cleanSites) {
            boolean selected = active != null && site.getKey().equals(active.getKey());
            boolean isP2p = DisplayTextCleaner.isMagnetSite(site);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setClickable(true);
            row.setSelected(selected);
            row.setBackground(CinemaTheme.drawerItemBg());
            int padH = ResUtil.dp2px(12);
            int padV = ResUtil.dp2px(10);
            row.setPadding(padH, padV, padH, padV);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = ResUtil.dp2px(4);
            row.setLayoutParams(rlp);

            TextView tv = new TextView(this);
            tv.setText(DisplayTextCleaner.cleanName(site.getName()));
            tv.setDuplicateParentStateEnabled(true);
            tv.setTextColor(CinemaTheme.pillTextColors());
            if (selected) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
            tv.setTextSize(14);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tv.setLayoutParams(tlp);
            row.addView(tv);

            String problem = getSiteProblem(nodeUrl, site);
            if (isP2p || !problem.isEmpty()) {
                TextView p2pBadge = new TextView(this);
                p2pBadge.setText(problem.isEmpty() ? "P2P / 磁力" : problem);
                p2pBadge.setTextSize(10);
                p2pBadge.setTextColor(Color.parseColor("#FFF59E0B"));
                GradientDrawable pbg = new GradientDrawable();
                pbg.setCornerRadius(ResUtil.dp2px(4));
                pbg.setColor(Color.parseColor("#24F59E0B"));
                p2pBadge.setBackground(pbg);
                p2pBadge.setPadding(ResUtil.dp2px(6), ResUtil.dp2px(2), ResUtil.dp2px(6), ResUtil.dp2px(2));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.setMarginStart(ResUtil.dp2px(6));
                p2pBadge.setLayoutParams(plp);
                row.addView(p2pBadge);
            } else if (selected) {
                ImageView check = new ImageView(this);
                check.setImageResource(R.drawable.ic_kdy_check);
                check.setDuplicateParentStateEnabled(true);
                androidx.core.widget.ImageViewCompat.setImageTintList(check, CinemaTheme.iconTintColors());
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ResUtil.dp2px(16), ResUtil.dp2px(16));
                clp.setMarginStart(ResUtil.dp2px(6));
                check.setLayoutParams(clp);
                row.addView(check);
            }

            row.setOnClickListener(v -> {
                setSite(site);
                closeLeftDrawer();
            });
            mBinding.leftDrawerList.addView(row);
        }
        if (hidden > 0) addHiddenSitesToggle(hidden);
        mDrawerNav.endRender();
    }

    private String getSiteProblem(String nodeUrl, Site site) {
        if (SiteHealth.isUnsupported(site)) return "不支持";
        String state = SiteHealth.getState(nodeUrl, site.getKey());
        if (SiteHealth.EMPTY.equals(state)) return "没内容";
        return SiteHealth.FAIL.equals(state) ? "打不开" : "";
    }

    /** 列表末尾的开关：被隐藏的站源随时可以找回来 */
    private void addHiddenSitesToggle(int hidden) {
        TextView tv = new TextView(this);
        tv.setText(mShowHiddenSites ? "收起没内容或打不开的站源" : "已隐藏 " + hidden + " 个没内容或打不开的站源，按确认键显示");
        tv.setTextSize(13);
        tv.setTextColor(CinemaTheme.pillSubTextColors());
        tv.setBackground(CinemaTheme.drawerItemBg());
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(10), ResUtil.dp2px(12), ResUtil.dp2px(10));
        tv.setOnClickListener(v -> {
            mShowHiddenSites = !mShowHiddenSites;
            renderLeftDrawerContent();
        });
        mBinding.leftDrawerList.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void renderDrawerNodes() {
        mDrawerNav.beginRender();
        mBinding.leftDrawerList.removeAllViews();
        App.execute(() -> {
            List<Config> configs = AutoSourceManager.getNodes();
            String currentUrl = VodConfig.getUrl();
            // 提前在后台读好各节点的检测结果，主线程直接用
            for (Config cfg : configs) SiteHealth.getOkCount(cfg.getUrl());
            String pinnedUrl = AutoSourceManager.getPinnedDefaultUrl();
            App.post(() -> {
                if (isFinishing() || isDestroyed() || mLeftTabSites) return;
                mBinding.leftDrawerList.removeAllViews();
                if (configs.isEmpty()) {
                    addDrawerEmptyHint("暂无节点，请点击上方「云端同步」");
                    mDrawerNav.endRender();
                    return;
                }
                for (Config cfg : configs) {
                    if (cfg == null || cfg.isEmpty()) continue;
                    boolean isCurrent = cfg.getUrl().equals(currentUrl);
                    boolean isPinned = cfg.getUrl().equals(pinnedUrl);
                    mBinding.leftDrawerList.addView(buildNodeCard(cfg, isCurrent, isPinned));
                }
                mDrawerNav.endRender();
            });
        });
    }

    private View buildNodeCard(Config cfg, boolean isCurrent, boolean isPinned) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setSelected(isCurrent);
        card.setBackground(CinemaTheme.drawerItemBg());
        int padH = ResUtil.dp2px(12);
        int padV = ResUtil.dp2px(10);
        card.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = ResUtil.dp2px(7);
        card.setLayoutParams(clp);

        // Left info column
        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setDuplicateParentStateEnabled(true);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String rawName = cfg.getDesc();
        boolean isCnOnly = rawName.contains("[仅国内]");
        String siteCountTag = "";
        Matcher cm = Pattern.compile("(\\d+站)").matcher(rawName);
        if (cm.find()) siteCountTag = cm.group(1);
        String displayTitle = rawName
                .replace("[海外直连]", "")
                .replace("[仅国内]", "")
                .replaceAll("\\s*[·•]?\\s*\\d+站", "")
                .trim();
        displayTitle = DisplayTextCleaner.cleanName(displayTitle);

        TextView tvName = new TextView(this);
        tvName.setText(displayTitle);
        tvName.setDuplicateParentStateEnabled(true);
        tvName.setTextColor(CinemaTheme.pillTextColors());
        if (isCurrent) tvName.setTypeface(tvName.getTypeface(), android.graphics.Typeface.BOLD);
        tvName.setTextSize(14);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        infoCol.addView(tvName);

        // Second row: region badge + status
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = ResUtil.dp2px(4);
        metaRow.setLayoutParams(mlp);

        TextView badge = new TextView(this);
        badge.setText(isCnOnly ? "仅国内" : "海外直连");
        badge.setTextSize(10);
        badge.setTextColor(Color.parseColor(isCnOnly ? "#FFD97706" : "#FF3B82F6"));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ResUtil.dp2px(4));
        bg.setColor(Color.parseColor(isCnOnly ? "#26F59E0B" : "#263B82F6"));
        badge.setBackground(bg);
        badge.setPadding(ResUtil.dp2px(6), ResUtil.dp2px(1), ResUtil.dp2px(6), ResUtil.dp2px(1));
        metaRow.addView(badge);

        int okCount = SiteHealth.getOkCount(cfg.getUrl());
        String countText = siteCountTag.replace("站", " 个站源");
        if (okCount >= 0) countText = (countText.isEmpty() ? "" : countText + " · ") + "已测出 " + okCount + " 个可用";
        if (!countText.isEmpty()) {
            TextView cntBadge = new TextView(this);
            cntBadge.setText(countText);
            cntBadge.setTextSize(10);
            cntBadge.setDuplicateParentStateEnabled(true);
            cntBadge.setTextColor(CinemaTheme.pillSubTextColors());
            LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cblp.setMarginStart(ResUtil.dp2px(6));
            cntBadge.setLayoutParams(cblp);
            metaRow.addView(cntBadge);
        }

        if (isPinned) {
            TextView defTag = new TextView(this);
            defTag.setText("默认源");
            defTag.setTextSize(10);
            defTag.setTextColor(Color.parseColor("#FFD97706"));
            LinearLayout.LayoutParams dtp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dtp.setMarginStart(ResUtil.dp2px(6));
            defTag.setLayoutParams(dtp);
            metaRow.addView(defTag);
        } else if (isCurrent) {
            TextView curTag = new TextView(this);
            curTag.setText("当前使用");
            curTag.setTextSize(10);
            curTag.setTextColor(Color.parseColor("#FF3B82F6"));
            LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ctp.setMarginStart(ResUtil.dp2px(6));
            curTag.setLayoutParams(ctp);
            metaRow.addView(curTag);
        }
        infoCol.addView(metaRow);
        card.addView(infoCol);

        // Independent Star-Pin Default Button
        FrameLayout pinBtn = new FrameLayout(this);
        // 遥控器长按节点即可设为默认，按钮本身不占焦点，这样按右键能直接切到站源列表
        pinBtn.setFocusable(false);
        pinBtn.setClickable(true);
        pinBtn.setBackground(CinemaTheme.glassCircleBg());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ResUtil.dp2px(32), ResUtil.dp2px(32));
        plp.setMarginStart(ResUtil.dp2px(8));
        pinBtn.setLayoutParams(plp);
        ImageView pinIcon = new ImageView(this);
        pinIcon.setImageResource(isPinned ? R.drawable.ic_kdy_pin_filled : R.drawable.ic_kdy_pin);
        if (!isPinned) {
            pinIcon.setDuplicateParentStateEnabled(true);
            androidx.core.widget.ImageViewCompat.setImageTintList(pinIcon, CinemaTheme.iconTintColors());
        }
        FrameLayout.LayoutParams pilp = new FrameLayout.LayoutParams(ResUtil.dp2px(16), ResUtil.dp2px(16), Gravity.CENTER);
        pinIcon.setLayoutParams(pilp);
        pinBtn.addView(pinIcon);

        pinBtn.setOnClickListener(v -> App.execute(() -> {
            if (isPinned) {
                AutoSourceManager.clearPinnedDefault();
                App.post(() -> {
                    Notify.show("已取消默认源锁定");
                    renderLeftDrawerContent();
                });
            } else {
                AutoSourceManager.pinDefaultSource(cfg);
                App.post(() -> {
                    Notify.show("已设为默认源：" + DisplayTextCleaner.cleanName(cfg.getDesc()));
                    AutoSourceManager.resetFailoverCounter();
                    renderLeftDrawerContent();
                    switchToNode(cfg);
                });
            }
        }));
        card.addView(pinBtn);

        // Click node card -> immediately update top bar & load the exact chosen Config directly!
        card.setOnClickListener(v -> {
            mLeftTabSites = true;
            closeLeftDrawer();
            switchToNode(cfg);
        });

        // Long press on TV remote -> pin as default!
        card.setOnLongClickListener(v -> {
            pinBtn.performClick();
            return true;
        });

        return card;
    }

    private void addDrawerEmptyHint(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#8CFFFFFF"));
        tv.setTextSize(13);
        tv.setPadding(ResUtil.dp2px(8), ResUtil.dp2px(20), ResUtil.dp2px(8), ResUtil.dp2px(20));
        mBinding.leftDrawerList.addView(tv);
    }

    // ==================== RIGHT SLIDE-IN MOVIE DETAIL DRAWER (1A + 2A) ====================

    private void openRightDetailDrawer(Vod item) {
        if (mLeftDrawerOpen) closeLeftDrawer();
        if (mHistoryDrawerOpen) closeHistoryDrawer();
        if (mKeepDrawerOpen) closeKeepDrawer();
        rememberFocusBeforeDrawer();
        lockMainCanvasFocus(true);
        mDetailVod = item;
        mRightDrawerOpen = true;
        int token = ++mDetailRequestToken;

        // Immediately bind basic info + anti-hotlink full-bleed poster via ImgUtil!
        mBinding.detailTitle.setText(item.getVodName());
        String cleanSite = DisplayTextCleaner.cleanName(getHome().getName());
        mBinding.detailSiteBadge.setText(TextUtils.isEmpty(cleanSite) ? "影片详情" : "来源 · " + cleanSite);

        String remark = DisplayTextCleaner.cleanRemarks(item.getVodRemarks());
        if (!TextUtils.isEmpty(remark)) {
            mBinding.detailBadge.setText(remark);
            mBinding.detailBadge.setVisibility(View.VISIBLE);
        } else {
            mBinding.detailBadge.setVisibility(View.GONE);
        }

        ImgUtil.rect(item.getVodName(), item.getVodPic(), mBinding.detailPoster);

        bindVodDetailFields(item, true);
        refreshDetailKeepIcon(item);

        mBinding.rightDrawerOverlay.setVisibility(View.VISIBLE);
        mBinding.rightDrawerOverlay.setAlpha(0f);
        mBinding.rightDrawerOverlay.animate().alpha(1f).setDuration(190).start();
        mBinding.rightDrawerPanel.post(() -> {
            float w = mBinding.rightDrawerPanel.getWidth();
            if (w <= 0) w = ResUtil.dp2px(410);
            mBinding.rightDrawerPanel.setTranslationX(w);
            mBinding.rightDrawerPanel.animate()
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            mBinding.btnDetailPlay.requestFocus();
        });

        fetchFullVodDetailAsync(item, token);
    }

    private void closeRightDrawer() {
        if (!mRightDrawerOpen) return;
        mRightDrawerOpen = false;
        float w = mBinding.rightDrawerPanel.getWidth();
        if (w <= 0) w = ResUtil.dp2px(410);
        mBinding.rightDrawerPanel.animate()
                .translationX(w)
                .setDuration(170)
                .start();
        mBinding.rightDrawerOverlay.animate()
                .alpha(0f)
                .setDuration(170)
                .withEndAction(() -> {
                    mBinding.rightDrawerOverlay.setVisibility(View.GONE);
                    restoreFocusAfterDrawer();
                })
                .start();
    }

    private void bindVodDetailFields(Vod v, boolean isInitial) {
        List<String> metaParts = new ArrayList<>();
        if (!TextUtils.isEmpty(v.getVodYear())) metaParts.add(v.getVodYear());
        if (!TextUtils.isEmpty(v.getVodArea())) metaParts.add(v.getVodArea());
        if (!TextUtils.isEmpty(v.getTypeName())) metaParts.add(v.getTypeName());
        mBinding.detailMeta.setText(metaParts.isEmpty() ? (isInitial ? "正在读取影片信息..." : "高清片源 · 点击下方立即播放") : TextUtils.join(" · ", metaParts));

        if (!TextUtils.isEmpty(v.getVodDirector())) {
            mBinding.detailDirector.setText("导演：" + v.getVodDirector());
            mBinding.detailDirector.setVisibility(View.VISIBLE);
        } else {
            mBinding.detailDirector.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(v.getVodActor())) {
            mBinding.detailActors.setText("主演：" + v.getVodActor());
            mBinding.detailActors.setVisibility(View.VISIBLE);
        } else {
            mBinding.detailActors.setVisibility(View.GONE);
        }

        String synopsis = DisplayTextCleaner.cleanHtml(v.getVodContent());
        if (!TextUtils.isEmpty(synopsis)) {
            mBinding.detailSynopsis.setText(synopsis);
        } else if (isInitial) {
            mBinding.detailSynopsis.setText("正在获取剧情简介...");
        } else {
            mBinding.detailSynopsis.setText(getHome().isIndex()
                    ? "当前为豆瓣推荐榜单，点击「立即播放」将自动全网并发聚合 4K 与高清线路。"
                    : "该站点暂未提供文字简介，点击「立即播放」即可观看。");
        }
    }

    private void fetchFullVodDetailAsync(Vod baseVod, int token) {
        Site site = getHome();
        App.execute(() -> {
            Vod full = null;
            try {
                if (site != null && !site.isEmpty() && !site.isIndex() && !TextUtils.isEmpty(baseVod.getVodId()) && site.getType() == 3) {
                    Spider spider = site.recent().spider();
                    String json = spider.detailContent(Collections.singletonList(baseVod.getVodId()));
                    Result res = Result.fromJson(json);
                    if (res != null && res.getList() != null && !res.getList().isEmpty()) {
                        full = res.getList().get(0);
                    }
                }
            } catch (Throwable ignored) {
            }
            final Vod resolved = full != null ? full : baseVod;

            // Enrich missing rating / year / duration / director / actors / synopsis from Douban public API!
            boolean needEnrich = TextUtils.isEmpty(resolved.getVodDirector())
                    || TextUtils.isEmpty(resolved.getVodActor())
                    || TextUtils.isEmpty(resolved.getVodYear())
                    || TextUtils.isEmpty(resolved.getVodContent());
            final DoubanMetadataHelper.Info douban = needEnrich
                    ? DoubanMetadataHelper.fetch(resolved.getVodId(), resolved.getVodName())
                    : null;

            App.post(() -> {
                if (token != mDetailRequestToken || !mRightDrawerOpen || isFinishing() || isDestroyed()) return;
                // Keep already-working home poster intact! Only load resolved poster if base poster was empty.
                if (TextUtils.isEmpty(baseVod.getVodPic()) && !TextUtils.isEmpty(resolved.getVodPic())) {
                    ImgUtil.rect(resolved.getVodName(), resolved.getVodPic(), mBinding.detailPoster);
                }

                // Merge rating/remarks cleanly without duplicating rating (e.g. avoid "评分: 8.4 · 豆瓣8.4")
                String rm = DisplayTextCleaner.cleanRemarks(resolved.getVodRemarks());
                if (TextUtils.isEmpty(rm)) rm = DisplayTextCleaner.cleanRemarks(baseVod.getVodRemarks());
                if (douban != null && !TextUtils.isEmpty(douban.rate) && !"0".equals(douban.rate) && !"0.0".equals(douban.rate)) {
                    if (TextUtils.isEmpty(rm) || rm.contains(douban.rate) || rm.matches(".*\\d\\.\\d.*")) {
                        rm = "★ " + douban.rate;
                    } else {
                        rm = rm + " · ★ " + douban.rate;
                    }
                }
                if (!TextUtils.isEmpty(rm)) {
                    mBinding.detailBadge.setText(rm);
                    mBinding.detailBadge.setVisibility(View.VISIBLE);
                } else {
                    mBinding.detailBadge.setVisibility(View.GONE);
                }

                // Merge year / duration / region / types
                List<String> metaParts = new ArrayList<>();
                String year = !TextUtils.isEmpty(resolved.getVodYear()) ? resolved.getVodYear() : (douban != null ? douban.year : "");
                String duration = douban != null ? douban.duration : "";
                String area = !TextUtils.isEmpty(resolved.getVodArea()) ? resolved.getVodArea() : (douban != null ? douban.region : "");
                String types = !TextUtils.isEmpty(resolved.getTypeName()) ? resolved.getTypeName() : (douban != null ? douban.types : "");
                if (!TextUtils.isEmpty(year)) metaParts.add(year);
                if (!TextUtils.isEmpty(duration)) metaParts.add(duration);
                if (!TextUtils.isEmpty(area)) metaParts.add(area);
                if (!TextUtils.isEmpty(types)) metaParts.add(types);
                mBinding.detailMeta.setText(metaParts.isEmpty() ? "高清片源 · 点击下方立即播放" : TextUtils.join(" · ", metaParts));

                // Merge director
                String director = !TextUtils.isEmpty(resolved.getVodDirector()) ? resolved.getVodDirector() : (douban != null ? douban.directors : "");
                if (!TextUtils.isEmpty(director)) {
                    mBinding.detailDirector.setText("导演：" + director);
                    mBinding.detailDirector.setVisibility(View.VISIBLE);
                } else {
                    mBinding.detailDirector.setVisibility(View.GONE);
                }

                // Merge actors
                String actors = !TextUtils.isEmpty(resolved.getVodActor()) ? resolved.getVodActor() : (douban != null ? douban.actors : "");
                if (!TextUtils.isEmpty(actors)) {
                    mBinding.detailActors.setText("主演：" + actors);
                    mBinding.detailActors.setVisibility(View.VISIBLE);
                } else {
                    mBinding.detailActors.setVisibility(View.GONE);
                }

                // Merge synopsis
                String synopsis = DisplayTextCleaner.cleanHtml(resolved.getVodContent());
                if (TextUtils.isEmpty(synopsis) && douban != null) synopsis = douban.intro;
                if (!TextUtils.isEmpty(synopsis)) {
                    mBinding.detailSynopsis.setText(synopsis);
                } else {
                    mBinding.detailSynopsis.setText(getHome().isIndex()
                            ? "点击「立即播放」将自动并发搜索全网 4K 与高清线路。"
                            : "该站点暂未提供文字简介，点击「立即播放」即可观看。");
                }
            });
        });
    }

    private void playCurrentDetailVod() {
        Vod item = mDetailVod;
        closeRightDrawer();
        if (item == null) return;
        if (item.isAction()) mViewModel.action(getHome().getKey(), item.getAction());
        else if (getHome().isIndex()) CollectActivity.start(getActivity(), item.getVodName());
        else VideoActivity.start(this, getHome().getKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    private String makeKeepKey(Vod item) {
        return getHome().getKey() + AppDatabase.SYMBOL + item.getVodId() + AppDatabase.SYMBOL + VodConfig.getCid();
    }

    private void refreshDetailKeepIcon(Vod item) {
        if (item == null) return;
        String key = makeKeepKey(item);
        App.execute(() -> {
            boolean kept = Keep.find(key) != null;
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (kept) {
                    mBinding.ivDetailKeep.setColorFilter(Color.parseColor("#FFD97706"));
                } else {
                    mBinding.ivDetailKeep.clearColorFilter();
                }
            });
        });
    }

    private void toggleCurrentDetailKeep() {
        Vod item = mDetailVod;
        if (item == null) return;
        String key = makeKeepKey(item);
        App.execute(() -> {
            Keep exist = Keep.find(key);
            if (exist != null) {
                exist.delete();
                App.post(() -> {
                    Notify.show("已取消收藏");
                    refreshDetailKeepIcon(item);
                });
            } else {
                Keep k = new Keep();
                k.setKey(key);
                k.setCid(VodConfig.getCid());
                k.setSiteName(DisplayTextCleaner.cleanName(getHome().getName()));
                k.setVodName(item.getVodName());
                k.setVodPic(item.getVodPic());
                k.setCreateTime(System.currentTimeMillis());
                k.save();
                App.post(() -> {
                    Notify.show("已加入收藏");
                    refreshDetailKeepIcon(item);
                });
            }
        });
    }

    // ==================== RIGHT SLIDE-IN WATCH HISTORY DRAWER ====================

    private void openHistoryDrawer() {
        if (mLeftDrawerOpen) closeLeftDrawer();
        if (mRightDrawerOpen) closeRightDrawer();
        if (mKeepDrawerOpen) closeKeepDrawer();
        rememberFocusBeforeDrawer();
        lockMainCanvasFocus(true);
        mHistoryDrawerOpen = true;
        renderHistoryDrawer(true);
        mBinding.historyDrawerOverlay.setVisibility(View.VISIBLE);
        mBinding.historyDrawerOverlay.setAlpha(0f);
        mBinding.historyDrawerOverlay.animate().alpha(1f).setDuration(190).start();
        mBinding.historyDrawerPanel.post(() -> {
            float w = mBinding.historyDrawerPanel.getWidth();
            if (w <= 0) w = ResUtil.dp2px(380);
            mBinding.historyDrawerPanel.setTranslationX(w);
            mBinding.historyDrawerPanel.animate()
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        });
    }

    private void closeHistoryDrawer() {
        if (!mHistoryDrawerOpen) return;
        mHistoryDrawerOpen = false;
        float w = mBinding.historyDrawerPanel.getWidth();
        if (w <= 0) w = ResUtil.dp2px(380);
        mBinding.historyDrawerPanel.animate()
                .translationX(w)
                .setDuration(170)
                .start();
        mBinding.historyDrawerOverlay.animate()
                .alpha(0f)
                .setDuration(170)
                .withEndAction(() -> {
                    mBinding.historyDrawerOverlay.setVisibility(View.GONE);
                    restoreFocusAfterDrawer();
                })
                .start();
    }

    private void refreshHistoryDrawer() {
        if (mHistoryDrawerOpen && !isFinishing() && !isDestroyed()) renderHistoryDrawer();
    }

    private void refreshKeepDrawer() {
        if (mKeepDrawerOpen && !isFinishing() && !isDestroyed()) renderKeepDrawer();
    }

    private void renderHistoryDrawer() {
        renderHistoryDrawer(false);
    }

    private void renderHistoryDrawer(boolean requestInitialFocus) {
        App.execute(() -> {
            List<History> items = History.getAll();
            HashMap<Integer, String> nodeNames = new HashMap<>();
            List<Config> configs = Config.getAll(0);
            if (configs != null) {
                for (Config c : configs) {
                    if (c == null) continue;
                    String clean = DisplayTextCleaner.cleanName(
                            c.getDesc()
                                    .replace("[海外直连]", "")
                                    .replace("[仅国内]", "")
                                    .replaceAll("\\s*[·•]?\\s*\\d+站", "")
                                    .replaceAll("\\(\\d+ms\\)", "")
                                    .trim());
                    nodeNames.put(c.getId(), clean);
                }
            }
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                mBinding.historyDrawerList.removeAllViews();
                if (items == null || items.isEmpty()) {
                    TextView empty = new TextView(this);
                    empty.setText("暂无观看历史\n播放影片后会自动记录进度与原片源");
                    empty.setTextColor(Color.parseColor("#FF71717A"));
                    empty.setTextSize(13);
                    empty.setGravity(Gravity.CENTER);
                    empty.setLineSpacing(ResUtil.dp2px(4), 1f);
                    empty.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(48), ResUtil.dp2px(12), ResUtil.dp2px(48));
                    mBinding.historyDrawerList.addView(empty);
                    if (requestInitialFocus && mHistoryDrawerOpen) {
                        mBinding.btnClearAllHistory.requestFocus();
                    }
                    return;
                }
                int limit = Math.min(items.size(), 50);
                View firstRow = null;
                for (int i = 0; i < limit; i++) {
                    History h = items.get(i);
                    View row = buildHistoryDrawerRow(h, nodeNames.get(h.getCid()));
                    if (firstRow == null) firstRow = row;
                    mBinding.historyDrawerList.addView(row);
                }
                if (requestInitialFocus && mHistoryDrawerOpen && firstRow != null) {
                    View target = firstRow;
                    target.post(target::requestFocus);
                }
            });
        });
    }

    private View buildHistoryDrawerRow(History item, @Nullable String nodeName) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(CinemaTheme.drawerItemBg());
        int padH = ResUtil.dp2px(10);
        int padV = ResUtil.dp2px(9);
        row.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ResUtil.dp2px(6);
        row.setLayoutParams(rlp);

        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setCornerRadius(ResUtil.dp2px(6));
        tbg.setColor(Color.parseColor("#FF1C1C20"));
        thumb.setBackground(tbg);
        thumb.setClipToOutline(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ResUtil.dp2px(46), ResUtil.dp2px(62));
        thumb.setLayoutParams(tlp);
        ImgUtil.rect(item.getVodName(), item.getVodPic(), thumb);
        row.addView(thumb);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMarginStart(ResUtil.dp2px(12));
        info.setLayoutParams(ilp);

        TextView title = new TextView(this);
        title.setText(item.getVodName());
        title.setDuplicateParentStateEnabled(true);
        title.setTextColor(CinemaTheme.pillTextColors());
        title.setTextSize(14);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);

        StringBuilder prog = new StringBuilder();
        String ep = DisplayTextCleaner.cleanRemarks(item.getVodRemarks());
        if (!TextUtils.isEmpty(ep)) prog.append(ep);
        if (item.getPosition() > 0 && item.getDuration() > 0) {
            int pct = (int) Math.min(100, Math.max(1, item.getPosition() * 100 / item.getDuration()));
            if (prog.length() > 0) prog.append(" · ");
            prog.append("已看 ").append(pct).append("%");
        }
        TextView sub = new TextView(this);
        sub.setText(prog.length() > 0 ? prog.toString() : "点击继续播放");
        sub.setDuplicateParentStateEnabled(true);
        sub.setTextColor(CinemaTheme.pillSubTextColors());
        sub.setTextSize(12);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = ResUtil.dp2px(3);
        sub.setLayoutParams(slp);
        info.addView(sub);

        StringBuilder src = new StringBuilder();
        boolean sameNode = item.getCid() == VodConfig.getCid();
        if (!TextUtils.isEmpty(nodeName)) {
            src.append(sameNode ? nodeName : ("跨源 · " + nodeName));
        }
        String siteName = sameNode ? DisplayTextCleaner.cleanName(item.getSiteName()) : "";
        if (!TextUtils.isEmpty(siteName)) {
            if (src.length() > 0) src.append(" · ");
            src.append(siteName);
        }
        if (src.length() > 0) {
            TextView sourceTag = new TextView(this);
            sourceTag.setText(src.toString());
            sourceTag.setDuplicateParentStateEnabled(true);
            sourceTag.setTextColor(sameNode ? CinemaTheme.pillSubTextColors() : android.content.res.ColorStateList.valueOf(CinemaTheme.current().accent));
            sourceTag.setTextSize(11);
            sourceTag.setSingleLine(true);
            sourceTag.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stlp.topMargin = ResUtil.dp2px(2);
            sourceTag.setLayoutParams(stlp);
            info.addView(sourceTag);
        }

        row.addView(info);

        row.setOnClickListener(v -> {
            closeHistoryDrawer();
            onItemClick(item);
        });
        row.setOnLongClickListener(v -> {
            onItemDelete(item);
            Notify.show("已删除该条观看记录");
            return true;
        });
        return row;
    }

    // ==================== RIGHT SLIDE-IN KEEP / FAVORITE DRAWER ====================

    private void openKeepDrawer() {
        if (mLeftDrawerOpen) closeLeftDrawer();
        if (mRightDrawerOpen) closeRightDrawer();
        if (mHistoryDrawerOpen) closeHistoryDrawer();
        rememberFocusBeforeDrawer();
        lockMainCanvasFocus(true);
        mKeepDrawerOpen = true;
        renderKeepDrawer(true);
        mBinding.keepDrawerOverlay.setVisibility(View.VISIBLE);
        mBinding.keepDrawerOverlay.setAlpha(0f);
        mBinding.keepDrawerOverlay.animate().alpha(1f).setDuration(190).start();
        mBinding.keepDrawerPanel.post(() -> {
            float w = mBinding.keepDrawerPanel.getWidth();
            if (w <= 0) w = ResUtil.dp2px(380);
            mBinding.keepDrawerPanel.setTranslationX(w);
            mBinding.keepDrawerPanel.animate()
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        });
    }

    private void closeKeepDrawer() {
        if (!mKeepDrawerOpen) return;
        mKeepDrawerOpen = false;
        float w = mBinding.keepDrawerPanel.getWidth();
        if (w <= 0) w = ResUtil.dp2px(380);
        mBinding.keepDrawerPanel.animate()
                .translationX(w)
                .setDuration(170)
                .start();
        mBinding.keepDrawerOverlay.animate()
                .alpha(0f)
                .setDuration(170)
                .withEndAction(() -> {
                    mBinding.keepDrawerOverlay.setVisibility(View.GONE);
                    restoreFocusAfterDrawer();
                })
                .start();
    }

    private void renderKeepDrawer() {
        renderKeepDrawer(false);
    }

    private void renderKeepDrawer(boolean requestInitialFocus) {
        App.execute(() -> {
            List<Keep> items = Keep.getVod();
            HashMap<Integer, String> nodeNames = new HashMap<>();
            List<Config> configs = Config.getAll(0);
            if (configs != null) {
                for (Config c : configs) {
                    if (c == null) continue;
                    nodeNames.put(c.getId(), cleanNodeLabel(c.getDesc()));
                }
            }
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                mBinding.keepDrawerList.removeAllViews();
                if (items == null || items.isEmpty()) {
                    TextView empty = new TextView(this);
                    empty.setText("暂无收藏影片\n在影片详情或播放页点击收藏即可加入这里");
                    empty.setTextColor(CinemaTheme.current().textDim);
                    empty.setTextSize(13);
                    empty.setGravity(Gravity.CENTER);
                    empty.setLineSpacing(ResUtil.dp2px(4), 1f);
                    empty.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(48), ResUtil.dp2px(12), ResUtil.dp2px(48));
                    mBinding.keepDrawerList.addView(empty);
                    if (requestInitialFocus && mKeepDrawerOpen) {
                        mBinding.btnClearAllKeep.requestFocus();
                    }
                    return;
                }
                int limit = Math.min(items.size(), 60);
                View firstRow = null;
                for (int i = 0; i < limit; i++) {
                    Keep k = items.get(i);
                    View row = buildKeepDrawerRow(k, nodeNames.get(k.getCid()));
                    if (firstRow == null) firstRow = row;
                    mBinding.keepDrawerList.addView(row);
                }
                if (requestInitialFocus && mKeepDrawerOpen && firstRow != null) {
                    View target = firstRow;
                    target.post(target::requestFocus);
                }
            });
        });
    }

    private View buildKeepDrawerRow(Keep item, @Nullable String nodeName) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(CinemaTheme.drawerItemBg());
        int padH = ResUtil.dp2px(10);
        int padV = ResUtil.dp2px(9);
        row.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = ResUtil.dp2px(6);
        row.setLayoutParams(rlp);

        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable tbg = new GradientDrawable();
        tbg.setCornerRadius(ResUtil.dp2px(6));
        tbg.setColor(CinemaTheme.current().surface);
        thumb.setBackground(tbg);
        thumb.setClipToOutline(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ResUtil.dp2px(46), ResUtil.dp2px(62));
        thumb.setLayoutParams(tlp);
        ImgUtil.rect(item.getVodName(), item.getVodPic(), thumb);
        row.addView(thumb);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMarginStart(ResUtil.dp2px(12));
        info.setLayoutParams(ilp);

        TextView title = new TextView(this);
        title.setText(item.getVodName());
        title.setIncludeFontPadding(false);
        title.setDuplicateParentStateEnabled(true);
        title.setTextColor(CinemaTheme.pillTextColors());
        title.setTextSize(14);
        title.setTypeface(ObsidianDialog.appFont(this), android.graphics.Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);

        StringBuilder src = new StringBuilder();
        boolean sameNode = item.getCid() == VodConfig.getCid();
        if (!TextUtils.isEmpty(nodeName)) {
            src.append(sameNode ? nodeName : ("跨源 · " + nodeName));
        }
        String siteName = DisplayTextCleaner.cleanName(item.getSiteName());
        if (!TextUtils.isEmpty(siteName)) {
            if (src.length() > 0) src.append(" · ");
            src.append(siteName);
        }
        TextView sourceTag = new TextView(this);
        sourceTag.setText(src.length() > 0 ? src.toString() : "点击播放");
        sourceTag.setIncludeFontPadding(false);
        sourceTag.setDuplicateParentStateEnabled(true);
        sourceTag.setTextColor(sameNode ? CinemaTheme.pillSubTextColors() : android.content.res.ColorStateList.valueOf(CinemaTheme.current().accent));
        sourceTag.setTextSize(12);
        sourceTag.setSingleLine(true);
        sourceTag.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = ResUtil.dp2px(5);
        sourceTag.setLayoutParams(stlp);
        info.addView(sourceTag);

        row.addView(info);

        row.setOnClickListener(v -> {
            closeKeepDrawer();
            onKeepItemClick(item);
        });
        row.setOnLongClickListener(v -> {
            App.execute(() -> {
                item.delete();
                App.post(this::refreshKeepDrawer);
            });
            Notify.show("已取消收藏：" + item.getVodName());
            return true;
        });
        return row;
    }

    private void onKeepItemClick(Keep item) {
        if (item == null) return;
        if (item.getCid() == VodConfig.getCid() && VodConfig.get().hasSite(item.getSiteKey())) {
            VideoActivity.start(this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
            return;
        }
        App.execute(() -> {
            Config orig = Config.find(item.getCid());
            if (orig != null && !orig.isEmpty() && item.getCid() != VodConfig.getCid()) {
                orig.update();
                App.post(() -> {
                    Notify.progress(HomeActivity.this);
                    VodConfig.load(orig, new Callback() {
                        @Override
                        public void success() {
                            Notify.dismiss();
                            AutoSourceManager.resetFailoverCounter();
                            RefreshEvent.config();
                            RefreshEvent.video();
                            if (VodConfig.get().hasSite(item.getSiteKey())) {
                                VideoActivity.start(HomeActivity.this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
                            } else {
                                Notify.show("原站点已更新，正在为您全网搜索该片");
                                CollectActivity.start(HomeActivity.this, item.getVodName());
                            }
                        }

                        @Override
                        public void error(String msg) {
                            Notify.dismiss();
                            Notify.show("原节点暂不可用，正在为您全网搜索该片");
                            CollectActivity.start(HomeActivity.this, item.getVodName());
                        }
                    });
                });
            } else {
                App.post(() -> {
                    if (VodConfig.get().hasSite(item.getSiteKey())) {
                        VideoActivity.start(HomeActivity.this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
                    } else {
                        Notify.show("原站点已下线，正在为您全网搜索该片");
                        CollectActivity.start(HomeActivity.this, item.getVodName());
                    }
                });
            }
        });
    }

    // ==================== CORE DATA & SOURCE SYNC ====================

    private void syncRemoteSources(boolean preferBest) {
        showBgStatus("同步中...");
        AutoSourceManager.bootstrapIfNeeded(true, preferBest, (count, activeChanged, message) -> {
            hideBgStatus();
            if (!message.isEmpty()) Notify.show(message);
            if (mLeftDrawerOpen) renderLeftDrawerContent();
            if (activeChanged || count > 0) {
                AutoSourceManager.resetFailoverCounter();
                initConfig();
            }
        });
    }

    private void checkAction(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            VideoActivity.push(this, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
                loadLive("file:/" + FileChooser.getPathFromUri(this, intent.getData()));
            } else {
                VideoActivity.push(this, intent.getData().toString());
            }
        }
    }

    private void setRecyclerView() {
        CustomSelector selector = new CustomSelector();
        selector.addPresenter(Integer.class, new HeaderPresenter());
        selector.addPresenter(String.class, new ProgressPresenter());
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), VodPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), FuncPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), HistoryPresenter.class);
        selector.addPresenter(FooterPresenter.Footer.class, new FooterPresenter());
        mBinding.recycler.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mWall = new PosterWall(mBinding.recycler, mAdapter, this);
        final int vSpace = ResUtil.dp2px(16);
        mBinding.recycler.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                outRect.bottom = vSpace;
            }
        });
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.action.observe(this, result -> {
            if (result != null && !TextUtils.isEmpty(result.getMsg())) {
                Notify.show(result.getMsg());
            }
        });
        mViewModel.result.observe(this, this::onSiteResult);
    }

    private void onSiteResult(Result result) {
        if (mWall.isLoading()) {
            onMoreResult(result);
            return;
        }
        LoadStatus.end();
        if (TYPE_HISTORY.equals(mSelectedTypeId)) return;
        if (mSelectedTypeId.isEmpty() && mFolders.isEmpty() && result != null && !result.getTypes().isEmpty()) {
            setTypes(new ArrayList<>(result.getTypes()), result.getFilters());
        }
        if (SiteHealth.hasContent(result)) onSiteContent(result);
        else onSiteEmpty(result);
    }

    private void setTypes(List<Class> types, java.util.Map<String, List<Filter>> filters) {
        mHomeTypes = types;
        mHomeFilters = filters;
        mTree = new CategoryTree(types);
        mExtends.clear();
        mSubTop = "";
    }

    private void onSiteContent(Result result) {
        mSiteHasContent = true;
        mEmptySiteRetries = 0;
        if (mSelectedTypeId.isEmpty() && mFolders.isEmpty()) {
            mHasHomeRecommend = true;
            renderCategories();
        }
        // Cache this site + category result in memory for 5 min for 0ms instant tab switches!
        if (!TextUtils.isEmpty(getHome().getKey())) {
            if (mFolders.isEmpty()) {
                mCategoryCache.put(getCacheKey(), result);
                mCategoryCacheTime.put(getCacheKey(), System.currentTimeMillis());
            }
            SiteHealth.markOk(VodConfig.getUrl(), getHome().getKey());
        }
        addVideo(mResult = result);
        App.post(mHealthStarter, 4000);
        if (mFirstPostersLogged) return;
        mFirstPostersLogged = true;
        long elapsed = DiagLogUploader.elapsedSinceLaunchMs();
        DiagLogUploader.trace("First posters rendered: " + result.getList().size() + " items on site=" + getHome().getName());
        if (elapsed > 8000L) DiagLogUploader.uploadIfSlow(elapsed, "First posters took " + elapsed + "ms");
    }

    private void onSiteEmpty(Result result) {
        boolean failed = result != null && result.hasMsg();
        if (!mFolders.isEmpty()) {
            showMessage(SiteHealth.needLogin(result) ? result.getMsg() : failed ? "这个文件夹没打开" : "这个文件夹里没有内容", "按返回键回到上一层");
            return;
        }
        if (mSiteHasContent) {
            if (!failed && openFirstSub()) return;
            // 站点本身可用，只是这个分类为空或加载失败：留在原站，不标记失效
            mLoadFailed = failed;
            setFilterStatus(failed ? "没加载出来，再按一次确认键重试" : "没有符合条件的影片，换一个试试");
            if (failed) showMessage("这个分类没加载出来", "可能是网络或站源的问题，再按一次确认键可以重试");
            else if (isFiltered()) showMessage("没有符合筛选条件的影片", "在选中的分类上按确认键，换一个条件试试");
            else showMessage("这个分类暂无内容", "可以换一个分类看看");
            return;
        }
        List<String> order = mTree.getTryOrder();
        int next = mSelectedTypeId.isEmpty() ? 0 : order.indexOf(mSelectedTypeId) + 1;
        if ((!failed || mSelectedTypeId.isEmpty()) && next < order.size() && mCategoryTries < SiteHealth.MAX_CATEGORY) {
            // Site has categories but NO home recommendation list -> do NOT show a dead "推荐" tab!
            mCategoryTries++;
            mHasHomeRecommend = false;
            mSelectedTypeId = order.get(next);
            renderCategories();
            loadCategory(mSelectedTypeId);
            return;
        }
        String siteName = DisplayTextCleaner.cleanName(getHome().getName());
        if (SiteHealth.needLogin(result)) {
            renderCategories();
            showMessage("「" + siteName + "」需要先登录", result.getMsg());
            return;
        }
        // Remember empty site so it is hidden in Left Drawer (timeouts / errors may be temporary, leave them to the background check)!
        if (!failed) SiteHealth.markEmpty(VodConfig.getUrl(), getHome().getKey());
        boolean chosen = mEmptySiteRetries == 0;
        if (tryNextPlayableSite()) {
            String reason = "「" + siteName + "」" + (failed ? "打不开" : "没有内容") + "，已自动换到下一个站源";
            LoadStatus.note(reason);
            // 下一个站源可能很快就打开，另外提示一次，避免不知道为什么换了
            if (chosen) Notify.show(reason);
            return;
        }
        mEmptySiteRetries = 0;
        renderCategories();
        showMessage("「" + siteName + "」" + (failed ? "打不开" : "没有内容"),
                "自动换了几个站源也不行\n按菜单键可以自己选站源，再按 ← 可以换数据源节点");
        App.post(mHealthStarter, 1000);
    }

    /** 大类本身没有内容时改为打开第一个小类；用户主动选“全部”时不跳 */
    private boolean openFirstSub() {
        List<Class> subs = mTree.getChildren(mSelectedTypeId);
        if (!mAutoSub || subs.isEmpty() || mFilterDrawerOpen || isFiltered()) return false;
        loadCategory(subs.get(0).getTypeId(), false);
        return true;
    }

    // ==================== 翻页 / 筛选 / 文件夹 ====================

    private void loadMore(boolean retry) {
        if (isFinishing() || isDestroyed() || TYPE_HISTORY.equals(mSelectedTypeId)) return;
        int page = mWall.beginMore(retry);
        if (page > 0) requestPage(page, Constant.TIMEOUT_VOD);
    }

    private void onMoreResult(Result result) {
        if (result == null || result.hasMsg() && result.getList().isEmpty()) mWall.failMore();
        else mWall.endMore(result.getList(), result.getStyle(getHome().getStyle()), result.getPageCount());
    }

    private String getCurrentTid() {
        return mFolders.isEmpty() ? mSelectedTypeId : mFolders.get(mFolders.size() - 1).id;
    }

    private void requestPage(int page, long timeout) {
        // 复制一份筛选条件，避免后台请求期间被修改
        mViewModel.categoryContent(getHome().getKey(), getCurrentTid(), String.valueOf(page), true, new HashMap<>(getExtend()), timeout);
    }

    private List<Filter> getFilters() {
        List<Filter> items = new ArrayList<>();
        List<Filter> filters = mHomeFilters.get(mSelectedTypeId);
        if (filters == null) return items;
        // 个别站源会给出空条件，或者只有“全部”可选，都不显示
        for (Filter item : filters) if (item != null && !TextUtils.isEmpty(item.getKey()) && item.hasOption()) items.add(item);
        return items;
    }

    private HashMap<String, String> getExtend() {
        HashMap<String, String> extend = mExtends.get(mSelectedTypeId);
        if (extend != null) return extend;
        mExtends.put(mSelectedTypeId, extend = new HashMap<>());
        for (Filter filter : getFilters()) {
            if (filter.getInit() != null) extend.put(filter.getKey(), filter.getInit());
        }
        return extend;
    }

    /** 这个条件是否改成了和默认不同的值 */
    private boolean isChanged(Filter filter) {
        String value = getExtend().get(filter.getKey());
        String init = filter.getInit();
        return !(value == null ? "" : value).equals(init == null ? "" : init);
    }

    private boolean isFiltered() {
        for (Filter filter : getFilters()) if (isChanged(filter)) return true;
        return false;
    }

    /** 能筛选的分类选中后带一个小箭头，并在分类下方列出已选条件 */
    private void updateFilterState() {
        String target = getFilters().isEmpty() ? null : mSelectedTypeId;
        updateFilterArrow(mBinding.categoryContainer, target);
        updateFilterArrow(mBinding.subCategoryContainer, target);
        mBinding.filterSummary.removeAllViews();
        boolean visible = mFolders.isEmpty() && isFiltered();
        mBinding.filterSummary.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        mBinding.filterSummary.addView(createSummary("已筛选：", false));
        for (Filter filter : getFilters()) {
            if (!isChanged(filter)) continue;
            String name = FilterDrawer.getSelectedName(filter, getExtend());
            mBinding.filterSummary.addView(createSummary(name.isEmpty() ? FilterDrawer.getTitle(filter) + "不限" : name, true));
        }
    }

    private void updateFilterArrow(ViewGroup container, String typeId) {
        for (int i = 0; i < container.getChildCount(); i++) {
            TextView tab = (TextView) container.getChildAt(i);
            boolean show = typeId != null && typeId.equals(tab.getTag());
            if (show == (tab.getCompoundDrawables()[2] != null)) continue;
            android.graphics.drawable.Drawable arrow = show ? androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_kdy_chevron_down) : null;
            if (arrow != null) {
                arrow = arrow.mutate();
                arrow.setBounds(0, 0, ResUtil.dp2px(14), ResUtil.dp2px(14));
                arrow.setTintList(CinemaTheme.tabTextColors());
                tab.setCompoundDrawablePadding(ResUtil.dp2px(4));
            }
            tab.setCompoundDrawables(null, null, arrow, null);
        }
    }

    private TextView createSummary(String text, boolean chip) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(13);
        view.setSingleLine(true);
        view.setMaxWidth(ResUtil.dp2px(180));
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        view.setTypeface(ObsidianDialog.appFont(this));
        CinemaTheme.Palette palette = CinemaTheme.current();
        view.setTextColor(chip ? palette.accent : palette.textMuted);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginEnd(ResUtil.dp2px(chip ? 8 : 4));
        view.setLayoutParams(params);
        if (!chip) return view;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(ResUtil.dp2px(12));
        bg.setColor(palette.accent & 0x00FFFFFF | 0x26000000);
        view.setBackground(bg);
        view.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(5), ResUtil.dp2px(12), ResUtil.dp2px(5));
        return view;
    }

    private void openFilterDrawer() {
        Class type = mTree.get(mSelectedTypeId);
        if (type == null || isDrawerOpen()) return;
        rememberFocusBeforeDrawer();
        lockMainCanvasFocus(true);
        mFilterDrawerOpen = true;
        mFilterChanged = false;
        mBinding.filterDrawerTitle.setText("筛选 · " + DisplayTextCleaner.cleanName(type.getTypeName()));
        mBinding.filterDrawerStatus.setText("选好马上生效，按返回键看结果");
        mFilterDrawer.show(getFilters(), getExtend());
        mBinding.filterDrawerOverlay.animate().cancel();
        mBinding.filterDrawerOverlay.setVisibility(View.VISIBLE);
        mBinding.filterDrawerOverlay.setAlpha(0f);
        mBinding.filterDrawerOverlay.animate().alpha(1f).setDuration(190).withEndAction(null).start();
        mBinding.filterDrawerPanel.post(() -> {
            if (!mFilterDrawerOpen) return;
            float w = mBinding.filterDrawerPanel.getWidth();
            if (w <= 0) w = ResUtil.dp2px(424);
            mBinding.filterDrawerPanel.setTranslationX(w);
            mBinding.filterDrawerPanel.animate()
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            mFilterDrawer.focus();
        });
    }

    private void closeFilterDrawer() {
        if (!mFilterDrawerOpen) return;
        mFilterDrawerOpen = false;
        float w = mBinding.filterDrawerPanel.getWidth();
        if (w <= 0) w = ResUtil.dp2px(424);
        mBinding.filterDrawerPanel.animate().translationX(w).setDuration(170).start();
        mBinding.filterDrawerOverlay.animate()
                .alpha(0f)
                .setDuration(170)
                .withEndAction(() -> {
                    mBinding.filterDrawerOverlay.setVisibility(View.GONE);
                    if (isDrawerOpen()) return;
                    restoreFocusAfterDrawer();
                    if (!mFilterChanged) return;
                    // 改过条件：直接去看结果；还在加载就等内容出来再定位
                    if (mWall.hasPosters()) mWall.focusFirst();
                    else mFocusContent = LoadStatus.isActive();
                })
                .start();
    }

    private void onFilterSelect(Filter filter, String value) {
        String old = getExtend().get(filter.getKey());
        boolean same = TextUtils.isEmpty(old) ? TextUtils.isEmpty(value) : old.equals(value);
        if (same && !mLoadFailed) return;
        if (value == null) getExtend().remove(filter.getKey());
        else getExtend().put(filter.getKey(), value);
        applyFilter();
    }

    private void onFilterClear() {
        if (!isFiltered() && !mLoadFailed) return;
        mExtends.remove(mSelectedTypeId);
        applyFilter();
    }

    private void applyFilter() {
        mFilterChanged = true;
        mBinding.filterDrawerStatus.setText("正在筛选…");
        mFilterDrawer.update(getExtend());
        updateFilterState();
        loadContent("正在按条件筛选");
    }

    private void setFilterStatus(String text) {
        if (mFilterDrawerOpen && mFilterChanged) mBinding.filterDrawerStatus.setText(text);
    }

    private void openFolder(Vod item) {
        PosterWall.State state = mWall.save(getCurrentFocus());
        mWall.holdFocus();
        mFolders.add(new Folder(item.getVodId(), item.getVodName(), state));
        mFocusContent = true;
        updateFilterState();
        loadContent("正在打开文件夹「" + DisplayTextCleaner.cleanName(item.getVodName()) + "」");
    }

    private boolean closeFolder() {
        if (mFolders.isEmpty()) return false;
        mViewModel.cancel();
        LoadStatus.end();
        mFocusContent = false;
        mWall.holdFocus();
        mWall.restore(mFolders.remove(mFolders.size() - 1).state);
        updateFilterState();
        return true;
    }

    private String getCacheKey() {
        return getHome().getKey() + "::" + mSelectedTypeId + "::" + new java.util.TreeMap<>(getExtend());
    }

    private void showLoading() {
        mWall.showOnly(ProgressPresenter.LOADING);
    }

    private void showMessage(String title, String hint) {
        LoadStatus.message(title, hint);
        mWall.showOnly(ProgressPresenter.MESSAGE);
    }

    private boolean tryNextPlayableSite() {
        if (mEmptySiteRetries >= MAX_AUTO_SITES) return false;
        List<Site> sites = VodConfig.get().getSites();
        if (sites.size() <= 1) return false;
        String nodeUrl = VodConfig.getUrl();
        int cur = sites.indexOf(getHome());
        Site next = null;
        for (int step = 1; step < sites.size(); step++) {
            Site cand = sites.get((cur + step) % sites.size());
            if (DisplayTextCleaner.isJunkSite(cand) || DisplayTextCleaner.isConfigSite(cand) || DisplayTextCleaner.isMagnetSite(cand)) continue;
            if (SiteHealth.isHidden(nodeUrl, cand)) continue;
            if (next == null) next = cand;
            // 优先换到后台已检测出有内容的站源
            if (!SiteHealth.isOk(nodeUrl, cand.getKey())) continue;
            next = cand;
            break;
        }
        if (next == null) return false;
        mEmptySiteRetries++;
        VodConfig.get().setHome(next);
        setTypes(new ArrayList<>(), new HashMap<>());
        getVideo(TIMEOUT_AUTO);
        return true;
    }

    private void setAdapter() {
        // Zero redundant "更新推荐" header! Posters start cleanly right under the editorial category bar.
        mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
    }

    private void switchToNode(Config cfg) {
        if (cfg == null || cfg.isEmpty()) return;
        String cleanNode = cleanNodeLabel(cfg.getDesc());
        mBinding.tvCurrentSource.setText(TextUtils.isEmpty(cleanNode) ? "切换片源中..." : (cleanNode + " · 加载中..."));
        setTypes(new ArrayList<>(), new HashMap<>());
        mCategoryCache.clear();
        mCategoryCacheTime.clear();
        mBinding.categoryContainer.removeAllViews();
        mFolders.clear();
        closeFilterDrawer();
        renderSubCategories();
        updateFilterState();
        mViewModel.cancel();
        App.removeCallbacks(mHealthStarter);
        LoadStatus.beginNode(cleanNode, "正在连接节点");
        showLoading();
        setLoading(true);
        AutoSourceManager.resetFailoverCounter();
        DiagLogUploader.trace("switchToNode -> " + cleanNode);
        App.execute(() -> {
            cfg.update();
            App.post(() -> VodConfig.load(cfg, getCallback()));
        });
    }

    private String cleanNodeLabel(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        return DisplayTextCleaner.cleanName(
                raw.replace("[海外直连]", "")
                        .replace("[仅国内]", "")
                        .replaceAll("\\s*[·•]?\\s*\\d+站", "")
                        .replaceAll("\\(\\d+ms\\)", "")
                        .trim());
    }

    private void initConfig() {
        if (isLoading()) return;
        setLoading(true);
        DiagLogUploader.trace("initConfig start");
        App.execute(() -> {
            Config wall = Config.wall();
            Config live = Config.live();
            Config vod = Config.vod();
            if (!vod.isEmpty()) {
                // FAST BOOT: Immediately load local cached source without waiting for GitHub remote sync!
                DiagLogUploader.trace("Fast boot using cached node: " + cleanNodeLabel(vod.getDesc()));
                LoadStatus.name(cleanNodeLabel(vod.getDesc()));
                App.post(() -> {
                    WallConfig.get().init(wall);
                    LiveConfig.get().init(live).load();
                    VodConfig.get().init(vod).load(getCallback());
                });
                // Run cloud source refresh silently in background for future updates
                AutoSourceManager.bootstrapIfNeeded(false, (count, activeChanged, message) -> {
                    DiagLogUploader.trace("Background sync done: count=" + count + ", activeChanged=" + activeChanged);
                    if (mLeftDrawerOpen) renderLeftDrawerContent();
                });
            } else {
                // First install ever: fetch remote sources first
                DiagLogUploader.trace("First install bootstrap");
                LoadStatus.step("首次使用，正在从云端获取数据源节点");
                AutoSourceManager.bootstrapIfNeeded(false, (count, activeChanged, message) -> {
                    App.execute(() -> {
                        Config w2 = Config.wall();
                        Config l2 = Config.live();
                        Config v2 = Config.vod();
                        App.post(() -> {
                            WallConfig.get().init(w2);
                            LiveConfig.get().init(l2).load();
                            VodConfig.get().init(v2).load(getCallback());
                        });
                    });
                });
            }
        });
    }

    private void pickFastInitialSiteIfNeeded() {
        Site cur = getHome();
        String nodeUrl = VodConfig.getUrl();
        boolean badCurrent = cur == null || TextUtils.isEmpty(cur.getKey())
                || DisplayTextCleaner.isJunkSite(cur)
                || isConfigOrQrSite(cur)
                || SiteHealth.isHidden(nodeUrl, cur);
        if (!badCurrent) return;
        List<Site> sites = VodConfig.get().getSites();
        if (sites == null || sites.isEmpty()) return;
        for (Site s : sites) {
            if (s == null || TextUtils.isEmpty(s.getKey())) continue;
            if (DisplayTextCleaner.isJunkSite(s) || isConfigOrQrSite(s) || DisplayTextCleaner.isMagnetSite(s)) continue;
            if (SiteHealth.isHidden(nodeUrl, s)) continue;
            DiagLogUploader.trace("Auto-skipped slow/empty default site -> " + s.getName());
            VodConfig.get().setHome(s);
            return;
        }
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success() {
                mEmptySiteRetries = 0;
                setTypes(new ArrayList<>(), new HashMap<>());
                AutoSourceManager.resetFailoverCounter();
                DiagLogUploader.trace("VodConfig loaded: " + (VodConfig.get().getSites() != null ? VodConfig.get().getSites().size() : 0) + " sites");
                pickFastInitialSiteIfNeeded();
                mBinding.progressLayout.showContent();
                updateTopSourcePill();
                // 只处理一次外部打开的链接，避免之后每次切换节点都重复播放
                Intent intent = getIntent();
                setIntent(new Intent(HomeActivity.this, HomeActivity.class));
                checkAction(intent);
                getHistory();
                getVideo();
                setFocus();
            }

            @Override
            public void error(String msg) {
                DiagLogUploader.trace("VodConfig error: " + msg);
                String nodeName = cleanNodeLabel(VodConfig.getDesc());
                if (AutoSourceManager.tryFailover(this)) {
                    LoadStatus.beginNode("", "正在连接下一个节点");
                    if (!nodeName.isEmpty()) LoadStatus.note("节点「" + nodeName + "」打不开，已自动换下一个");
                    return;
                }
                mBinding.progressLayout.showContent();
                updateTopSourcePill();
                mResult = Result.empty();
                // 必须结束加载画面，否则会一直停在加载中
                renderCategories();
                showMessage(TextUtils.isEmpty(msg) ? "数据源节点打不开" : msg, "按菜单键，再按 ← 换一个数据源节点");
                setFocus();
            }
        };
    }

    private void loadLive(String url) {
        App.execute(() -> {
            Config config = Config.find(url, 1);
            App.post(() -> LiveConfig.load(config, new Callback() {
                @Override
                public void success() {
                    LiveActivity.start(getActivity());
                }
            }));
        });
    }

    private void setFocus() {
        setLoading(false);
        if (isDrawerOpen()) return;
        View cur = getCurrentFocus();
        if (cur != null && (isDescendantOf(cur, mBinding.categoryContainer) || isDescendantOf(cur, mBinding.subCategoryContainer) || isDescendantOf(cur, mBinding.toolbar))) {
            return;
        }
        mBinding.recycler.requestFocus();
    }

    private boolean isDescendantOf(View child, View parent) {
        if (child == null || parent == null) return false;
        View cur = child;
        while (cur != null) {
            if (cur == parent) return true;
            if (cur.getParent() instanceof View) cur = (View) cur.getParent();
            else break;
        }
        return false;
    }

    private void updateTopSourcePill() {
        String siteName = getHome() != null ? DisplayTextCleaner.cleanName(getHome().getName()) : "";
        String nodeName = cleanNodeLabel(VodConfig.getDesc());
        String label;
        if (!TextUtils.isEmpty(nodeName) && !TextUtils.isEmpty(siteName)) {
            label = nodeName + " · " + siteName;
        } else if (!TextUtils.isEmpty(siteName)) {
            label = siteName;
        } else if (!TextUtils.isEmpty(nodeName)) {
            label = nodeName;
        } else {
            label = "选择片源";
        }
        mBinding.tvCurrentSource.setText(label);
    }

    private void getVideo() {
        getVideo(Constant.TIMEOUT_VOD);
    }

    private void getVideo(long timeout) {
        mResult = Result.empty();
        mSiteHasContent = false;
        mSelectedTypeId = "";
        mHasHomeRecommend = true;
        mCategoryTries = 0;
        mSiteTimeout = timeout;
        mFolders.clear();
        mFocusContent = false;
        closeFilterDrawer();
        renderSubCategories();
        updateFilterState();
        updateTopSourcePill();
        if (getHome().getKey().isEmpty()) {
            showMessage("这个节点里没有站源", "按菜单键，再按 ← 换一个数据源节点");
            return;
        }
        LoadStatus.beginSite(DisplayTextCleaner.cleanName(getHome().getName()), "正在连接", timeout);
        showLoading();
        mViewModel.homeContent(timeout);
    }

    private void loadCategory(String typeId) {
        loadCategory(typeId, true);
    }

    private void loadCategory(String typeId, boolean autoSub) {
        mSelectedTypeId = typeId;
        mAutoSub = autoSub;
        mFolders.clear();
        mFocusContent = false;
        closeFilterDrawer();
        // CRITICAL: Update tab active states IN PLACE without removeAllViews() so TV remote focus NEVER jumps!
        updateCategoryTabSelection();
        renderSubCategories();
        updateFilterState();
        Class type = mTree.get(typeId);
        loadContent("正在获取「" + (type == null ? "推荐" : DisplayTextCleaner.cleanName(type.getTypeName())) + "」分类");
    }

    /** 加载当前分类 / 文件夹的第一页 */
    private void loadContent(String step) {
        // 上一个分类可能还在加载，先取消，避免它的结果混进来
        mViewModel.cancel();
        LoadStatus.end();
        mLoadFailed = false;
        mWall.reset();
        if (TYPE_HISTORY.equals(mSelectedTypeId)) {
            renderHistoryGridInMainArea();
            return;
        }
        // Check 5-minute in-memory per-site category cache for 0ms instant tab switches!
        if (mFolders.isEmpty() && !TextUtils.isEmpty(getHome().getKey())) {
            Result cached = mCategoryCache.get(getCacheKey());
            Long ts = mCategoryCacheTime.get(getCacheKey());
            if (cached != null && ts != null && (System.currentTimeMillis() - ts) < CATEGORY_CACHE_TTL_MS && !cached.getList().isEmpty()) {
                addVideo(mResult = cached);
                return;
            }
        }
        long timeout = mSiteHasContent ? Constant.TIMEOUT_VOD : mSiteTimeout;
        LoadStatus.beginSite(DisplayTextCleaner.cleanName(getHome().getName()), step, timeout);
        showLoading();
        if (getCurrentTid().isEmpty()) mViewModel.homeContent(timeout);
        else requestPage(1, timeout);
    }

    private void renderHistoryGridInMainArea() {
        mWall.reset();
        if (mCachedHistory == null || mCachedHistory.isEmpty()) return;
        int cols = Math.max(2, Product.getColumn(Style.rect()));
        for (List<History> rowItems : Lists.partition(mCachedHistory, cols)) {
            ArrayObjectAdapter rowAdapter = new ArrayObjectAdapter(mPresenter);
            rowAdapter.setItems(rowItems, null);
            mAdapter.add(new ListRow(rowAdapter));
        }
    }

    private void addVideo(Result result) {
        boolean paged = !getCurrentTid().isEmpty();
        // 大类里只有零星几部、节目都在小类里时，直接打开第一个小类
        if (paged && mFolders.isEmpty() && result.getList().size() < 5 && result.getPageCount() <= 1 && openFirstSub()) return;
        mWall.showFirst(result.getList(), result.getStyle(getHome().getStyle()), paged, result.getPageCount());
        setFilterStatus("找到 " + mWall.getCount() + " 部" + (mWall.isMore() ? "以上" : "") + "，按返回键去看");
        if (mFocusContent) mWall.focusFirst();
        mFocusContent = false;
    }

    private void renderCategories() {
        // Preserve focused tab typeId if user's remote cursor is currently on the category bar
        String focusedTypeId = null;
        View curFocus = getCurrentFocus();
        if (curFocus != null && isDescendantOf(curFocus, mBinding.categoryContainer) && curFocus.getTag() instanceof String) {
            focusedTypeId = (String) curFocus.getTag();
        }
        mBinding.categoryContainer.removeAllViews();
        boolean hasHistory = mCachedHistory != null && !mCachedHistory.isEmpty();
        mRenderedHistoryTab = hasHistory;
        mSubTop = "";
        renderSubCategories();
        updateFilterState();
        if (mHomeTypes.isEmpty() && !hasHistory) {
            mBinding.categoryScroll.setVisibility(View.GONE);
            mBinding.categoryDivider.setVisibility(View.GONE);
            return;
        }
        mBinding.categoryScroll.setVisibility(View.VISIBLE);
        mBinding.categoryDivider.setVisibility(View.VISIBLE);
        // ALWAYS place "最近观看" as Tab #1 (leftmost), while default active tab stays "推荐" or category #1!
        if (hasHistory) {
            addCategoryTab("最近观看", TYPE_HISTORY);
        }
        if (mHasHomeRecommend) {
            addCategoryTab("推荐", "");
        }
        for (Class c : mTree.getTops()) {
            addCategoryTab(DisplayTextCleaner.cleanName(c.getTypeName()), c.getTypeId());
        }
        updateFilterState();
        if (focusedTypeId != null) {
            for (int i = 0; i < mBinding.categoryContainer.getChildCount(); i++) {
                View child = mBinding.categoryContainer.getChildAt(i);
                if (focusedTypeId.equals(child.getTag())) {
                    child.requestFocus();
                    break;
                }
            }
        }
    }

    private void updateCategoryTabSelection() {
        android.graphics.Typeface tf = ObsidianDialog.appFont(this);
        for (int i = 0; i < mBinding.categoryContainer.getChildCount(); i++) {
            View tab = mBinding.categoryContainer.getChildAt(i);
            boolean active = mTree.getTop(mSelectedTypeId).equals(tab.getTag());
            tab.setSelected(active);
            if (tab instanceof TextView) {
                TextView tv = (TextView) tab;
                tv.setTypeface(tf, android.graphics.Typeface.NORMAL);
            }
        }
    }

    private void addCategoryTab(String label, String typeId) {
        TextView tab = createTab(label, typeId, 34);
        tab.setSelected(typeId.equals(mTree.getTop(mSelectedTypeId)));
        // 与顶栏按钮一致：方向键只移动焦点，按确认才打开
        tab.setOnClickListener(v -> onCategoryClick(typeId, true));
        mBinding.categoryContainer.addView(tab);
    }

    /** 在已选中的分类上再按一次：能筛选就打开筛选，否则重新加载 */
    private void onCategoryClick(String typeId, boolean autoSub) {
        boolean opened = typeId.equals(mSelectedTypeId) && mFolders.isEmpty() && !mLoadFailed;
        if (opened && !getFilters().isEmpty()) openFilterDrawer();
        else loadCategory(typeId, autoSub);
    }

    private TextView createTab(String label, String typeId, int height) {
        TextView tab = new TextView(this);
        tab.setTag(typeId);
        tab.setText(label);
        tab.setTextSize(14);
        tab.setIncludeFontPadding(false);
        tab.setGravity(Gravity.CENTER);
        tab.setFocusable(true);
        tab.setClickable(true);
        tab.setBackground(CinemaTheme.ghostBtnBg());
        tab.setTextColor(CinemaTheme.tabTextColors());
        tab.setTypeface(ObsidianDialog.appFont(this), android.graphics.Typeface.NORMAL);
        int padH = ResUtil.dp2px(14);
        tab.setPadding(padH, 0, padH, 0);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(height));
        tlp.setMarginEnd(ResUtil.dp2px(6));
        tab.setLayoutParams(tlp);
        return tab;
    }

    /** 当前大类有小类时多显示一行：全部 / 大陆 / 日韩 … */
    private void renderSubCategories() {
        Class top = mTree.get(mTree.getTop(mSelectedTypeId));
        List<Class> subs = top == null ? new ArrayList<>() : mTree.getChildren(top.getTypeId());
        String topId = subs.isEmpty() ? "" : top.getTypeId();
        if (!topId.equals(mSubTop) || topId.isEmpty()) {
            if (isDescendantOf(getCurrentFocus(), mBinding.subCategoryContainer)) focusActiveCategoryTab();
            mSubTop = topId;
            mBinding.subCategoryContainer.removeAllViews();
            mBinding.subCategoryScroll.scrollTo(0, 0);
            mBinding.subCategoryScroll.setVisibility(subs.isEmpty() ? View.GONE : View.VISIBLE);
            if (!subs.isEmpty()) addSubCategoryTab("全部", topId);
            for (Class sub : subs) addSubCategoryTab(DisplayTextCleaner.cleanName(CategoryTree.getShortName(top, sub)), sub.getTypeId());
        }
        for (int i = 0; i < mBinding.subCategoryContainer.getChildCount(); i++) {
            View tab = mBinding.subCategoryContainer.getChildAt(i);
            tab.setSelected(mSelectedTypeId.equals(tab.getTag()));
        }
    }

    private void addSubCategoryTab(String label, String typeId) {
        TextView tab = createTab(label, typeId, 30);
        tab.setOnClickListener(v -> onCategoryClick(typeId, false));
        mBinding.subCategoryContainer.addView(tab);
    }

    private void getHistory() {
        getHistory(false);
    }

    private void getHistory(boolean renew) {
        App.execute(() -> {
            List<History> items = History.getAll();
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                mCachedHistory = items != null ? new ArrayList<>(items) : new ArrayList<>();
                if (renew) mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
                mHistoryAdapter.setItems(mCachedHistory, null);

                boolean hasHistory = !mCachedHistory.isEmpty();
                if (hasHistory != mRenderedHistoryTab) {
                    renderCategories();
                }
                if (TYPE_HISTORY.equals(mSelectedTypeId)) {
                    if (hasHistory) {
                        renderHistoryGridInMainArea();
                    } else if (mHasHomeRecommend) {
                        loadCategory("");
                    } else if (!mHomeTypes.isEmpty()) {
                        loadCategory(mHomeTypes.get(0).getTypeId());
                    } else {
                        mWall.reset();
                    }
                }
            });
        });
    }

    private void setHistoryDelete(boolean delete) {
        if (mPresenter == null) return;
        mPresenter.setDelete(delete);
        if (TYPE_HISTORY.equals(mSelectedTypeId)) {
            mAdapter.notifyArrayItemRangeChanged(0, mAdapter.size());
        }
    }

    private void clearHistory() {
        App.execute(() -> {
            AppDatabase.get().getHistoryDao().delete();
            App.post(this::refreshHistoryDrawer);
        });
        mCachedHistory.clear();
        if (mPresenter != null) mPresenter.setDelete(false);
        mHistoryAdapter.clear();
        if (mRenderedHistoryTab) renderCategories();
        if (TYPE_HISTORY.equals(mSelectedTypeId)) {
            if (mHasHomeRecommend) loadCategory("");
            else if (!mHomeTypes.isEmpty()) loadCategory(mHomeTypes.get(0).getTypeId());
            else mWall.reset();
        }
    }

    private int getHistoryHeaderIndex() {
        return -1;
    }

    private int getHistoryIndex() {
        return -1;
    }

    private int getRecommendIndex() {
        return 0;
    }

    private boolean isLoading() {
        return loading;
    }

    private void setLoading(boolean loading) {
        this.loading = loading;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        super.onRefreshEvent(event);
        switch (event.getType()) {
            case CONFIG:
                updateTopSourcePill();
                break;
            case VIDEO:
                getVideo();
                break;
            case IMAGE:
                int index = getRecommendIndex();
                mAdapter.notifyArrayItemRangeChanged(index, mAdapter.size() - index);
                break;
            case HISTORY:
                getHistory();
                if (mHistoryDrawerOpen) renderHistoryDrawer();
                break;
            case KEEP:
                if (mKeepDrawerOpen) renderKeepDrawer();
                break;
            case SIZE:
                getVideo();
                getHistory(true);
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        switch (event.getType()) {
            case SEARCH:
                CollectActivity.start(this, event.getText());
                break;
            case PUSH:
                VideoActivity.push(this, event.getText());
                break;
            case SYNC_SUCCESS:
                Notify.show("扫码同步成功");
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCastEvent(CastEvent event) {
        if (VodConfig.get().getConfig() != null && VodConfig.get().getConfig().equals(event.getConfig())) {
            VideoActivity.cast(this, event.getHistory().update(VodConfig.getCid()));
        } else {
            VodConfig.load(event.getConfig(), getCallback(event));
        }
    }

    private Callback getCallback(CastEvent event) {
        return new Callback() {
            @Override
            public void success() {
                RefreshEvent.history();
                RefreshEvent.config();
                RefreshEvent.video();
                onCastEvent(event);
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
            }
        };
    }

    @Override
    public void onItemClick(Func item) {
        switch (item.getResId()) {
            case R.string.home_vod:
                VodActivity.start(this, mResult.clear());
                break;
            case R.string.home_live:
                LiveActivity.start(this);
                break;
            case R.string.home_search:
                SearchActivity.start(this);
                break;
            case R.string.home_keep:
                KeepActivity.start(this);
                break;
            case R.string.home_push:
                PushActivity.start(this);
                break;
            case R.string.home_cast:
                CastActivity.start(this);
                break;
            case R.string.home_setting:
                SettingActivity.start(this);
                break;
        }
    }

    private boolean isConfigOrQrSite(Site site) {
        return DisplayTextCleaner.isConfigSite(site);
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mWall.cancelMore();
            mViewModel.action(getHome().getKey(), item.getAction());
            return;
        }
        if (isConfigOrQrSite(getHome())) {
            VideoActivity.start(this, getHome().getKey(), item.getVodId(), item.getVodName(), item.getVodPic());
            return;
        }
        if (item.isFolder()) {
            openFolder(item);
            return;
        }
        // Option 1A + 2A: Clicking / pressing OK on any movie smoothly slides in the Right Detail Drawer!
        openRightDetailDrawer(item);
    }

    @Override
    public boolean onLongClick(Vod item) {
        CollectActivity.start(this, item.getVodName());
        return true;
    }

    @Override
    public void onItemClick(History item) {
        if (item == null) return;
        // Same node & site available -> resume immediately!
        if (item.getCid() == VodConfig.getCid() && VodConfig.get().hasSite(item.getSiteKey())) {
            VideoActivity.start(this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
            return;
        }
        // Cross-node smart resume: automatically switch back to the original node first!
        App.execute(() -> {
            Config orig = Config.find(item.getCid());
            if (orig != null && !orig.isEmpty() && item.getCid() != VodConfig.getCid()) {
                orig.update();
                App.post(() -> {
                    Notify.progress(HomeActivity.this);
                    VodConfig.load(orig, new Callback() {
                        @Override
                        public void success() {
                            Notify.dismiss();
                            AutoSourceManager.resetFailoverCounter();
                            RefreshEvent.config();
                            RefreshEvent.video();
                            if (VodConfig.get().hasSite(item.getSiteKey())) {
                                VideoActivity.start(HomeActivity.this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
                            } else {
                                Notify.show("原站点已更新，正在为您全网搜索该片");
                                CollectActivity.start(HomeActivity.this, item.getVodName());
                            }
                        }

                        @Override
                        public void error(String msg) {
                            Notify.dismiss();
                            Notify.show("原节点暂不可用，正在为您全网搜索该片");
                            CollectActivity.start(HomeActivity.this, item.getVodName());
                        }
                    });
                });
            } else {
                App.post(() -> {
                    if (VodConfig.get().hasSite(item.getSiteKey())) {
                        VideoActivity.start(HomeActivity.this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
                    } else {
                        Notify.show("原站点已下线，正在为您全网搜索该片");
                        CollectActivity.start(HomeActivity.this, item.getVodName());
                    }
                });
            }
        });
    }

    @Override
    public void onItemDelete(History item) {
        App.execute(() -> {
            AppDatabase.get().getHistoryDao().delete(item.getCid(), item.getKey());
            AppDatabase.get().getTrackDao().delete(item.getKey());
            App.post(this::refreshHistoryDrawer);
        });
        mCachedHistory.remove(item);
        mHistoryAdapter.remove(item);
        if (mCachedHistory.isEmpty()) {
            if (mPresenter != null) mPresenter.setDelete(false);
            if (mRenderedHistoryTab) renderCategories();
            if (TYPE_HISTORY.equals(mSelectedTypeId)) {
                if (mHasHomeRecommend) loadCategory("");
                else if (!mHomeTypes.isEmpty()) loadCategory(mHomeTypes.get(0).getTypeId());
                else mWall.reset();
            }
        } else if (TYPE_HISTORY.equals(mSelectedTypeId)) {
            renderHistoryGridInMainArea();
        }
    }

    @Override
    public boolean onLongClick() {
        if (mPresenter.isDelete()) clearHistory();
        else setHistoryDelete(true);
        return true;
    }

    public void setSite(Site item) {
        Site prev = getHome();
        if (isConfigOrQrSite(item) && prev != null && !isConfigOrQrSite(prev) && !TextUtils.isEmpty(prev.getKey())) {
            sReturnSiteKey = prev.getKey();
        }
        mCategoryCache.clear();
        mCategoryCacheTime.clear();
        mEmptySiteRetries = 0;
        VodConfig.get().setHome(item);
        updateTopSourcePill();
        setTypes(new ArrayList<>(), new HashMap<>());
        getVideo();
    }

    private boolean returnFromQrSiteIfNeeded() {
        Site cur = getHome();
        if (!isConfigOrQrSite(cur)) return false;
        Site target = null;
        if (!TextUtils.isEmpty(sReturnSiteKey) && VodConfig.get().hasSite(sReturnSiteKey)) {
            Site candidate = VodConfig.get().getSite(sReturnSiteKey);
            if (candidate != null && !isConfigOrQrSite(candidate)) target = candidate;
        }
        sReturnSiteKey = "";
        if (target == null) {
            List<Site> sites = VodConfig.get().getSites();
            if (sites != null) {
                for (Site s : sites) {
                    if (s != null && !isConfigOrQrSite(s) && !DisplayTextCleaner.isJunkSite(s)) {
                        target = s;
                        break;
                    }
                }
            }
        }
        if (target != null) {
            setSite(target);
            return true;
        }
        return false;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (KeyUtil.isMenuKey(event)) {
            if (mLeftDrawerOpen) closeLeftDrawer();
            else openLeftDrawer(true);
            return true;
        }
        if (mLeftDrawerOpen && mDrawerNav.onKey(event)) return true;
        if (mFilterDrawerOpen && mFilterDrawer.onKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && mWall.isLastRow(getCurrentFocus())) {
            loadMore(true);
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP
                && !mHeaderVisible
                && !isDrawerOpen()) {
            View cur = getCurrentFocus();
            if (isDescendantOf(cur, mBinding.categoryContainer)) {
                revealHeaderAndFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SiteHealth.setPaused(false);
        if (mAppliedThemeId != CinemaTheme.getThemeId()) {
            applyCurrentTheme();
        }
        mClock.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 看片或进入其他页面时不在后台检测，避免抢网速
        SiteHealth.setPaused(true);
        mClock.stop();
    }

    @Override
    protected boolean handleBack() {
        return true;
    }

    @Override
    protected void onBackPress() {
        if (mFilterDrawerOpen) {
            closeFilterDrawer();
        } else if (mKeepDrawerOpen) {
            closeKeepDrawer();
        } else if (mHistoryDrawerOpen) {
            closeHistoryDrawer();
        } else if (mRightDrawerOpen) {
            closeRightDrawer();
        } else if (mLeftDrawerOpen) {
            closeLeftDrawer();
        } else if (mBinding.progressLayout.isProgress()) {
            mBinding.progressLayout.showContent();
        } else if (mPresenter.isDelete()) {
            setHistoryDelete(false);
        } else if (closeFolder()) {
            // 回到上一层文件夹
        } else if (returnFromQrSiteIfNeeded()) {
            // Seamlessly returned from QR/Netdisk config site back to the movie poster wall!
        } else {
            View cur = getCurrentFocus();
            if (isDescendantOf(cur, mBinding.recycler) || isDescendantOf(cur, mBinding.subCategoryContainer)) {
                // Stage 1: Poster wall -> return focus to active Category Tab (keep scroll position!)
                if (!focusActiveCategoryTab()) {
                    revealHeaderAndFocus();
                }
            } else if (!mHeaderVisible || (cur != null && isDescendantOf(cur, mBinding.categoryContainer))) {
                // Stage 2: Category Tab (or hidden header) -> reveal and focus HeaderBar
                revealHeaderAndFocus();
            } else {
                // Stage 3: HeaderBar visible & focused -> confirm exit
                AppExit.confirm(this);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (mHeaderAnim != null) mHeaderAnim.cancel();
        App.removeCallbacks(mHealthStarter);
        LoadStatus.end();
        WallConfig.get().clear();
        LiveConfig.get().clear();
        VodConfig.get().clear();
        OkHttp.get().clear();
        // 主动退出时由 AppExit 统一备份与清理，避免并发写同一个备份文件或在主线程卡住
        if (!AppExit.isExiting()) {
            AppDatabase.backup();
            Server.get().stop();
            Source.get().exit();
        }
        super.onDestroy();
    }
}
