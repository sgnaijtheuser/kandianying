package com.fongmi.android.tv.ui.activity;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Func;
import com.fongmi.android.tv.bean.History;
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
import com.fongmi.android.tv.ui.custom.CustomTitleView;
import com.fongmi.android.tv.ui.dialog.LastWatchToast;
import com.fongmi.android.tv.ui.dialog.SiteDialog;
import com.fongmi.android.tv.ui.presenter.FuncPresenter;
import com.fongmi.android.tv.ui.presenter.HeaderPresenter;
import com.fongmi.android.tv.ui.presenter.HistoryPresenter;
import com.fongmi.android.tv.ui.presenter.ProgressPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.AutoSourceManager;
import com.fongmi.android.tv.utils.Clock;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.KeyUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.collect.Lists;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class HomeActivity extends BaseActivity implements CustomTitleView.Listener, VodPresenter.OnClickListener, FuncPresenter.OnClickListener, HistoryPresenter.OnClickListener {

    private ActivityHomeBinding mBinding;
    private ArrayObjectAdapter mHistoryAdapter;
    private HistoryPresenter mPresenter;
    private ArrayObjectAdapter mAdapter;
    private SiteViewModel mViewModel;
    private boolean loading;
    private Result mResult;
    private List<Class> mHomeTypes = new ArrayList<>();
    private String mSelectedTypeId = "";
    private Vod mFeaturedVod;
    private int mEmptySiteRetries = 0;
    private Clock mClock;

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
        mBinding.progressLayout.showProgress();
        Updater.get().start(this, false);
        mResult = Result.empty();
        Server.get().start();
        setRecyclerView();
        setViewModel();
        setAdapter();
        initConfig();
        setLogo();
    }

    @Override
    protected void initEvent() {
        mBinding.title.setListener(this);
        mBinding.btnDefaultSource.setOnClickListener(v -> showSourceManagerDialog());
        mBinding.btnNavSearch.setOnClickListener(v -> SearchActivity.start(this));
        mBinding.btnNavLive.setOnClickListener(v -> LiveActivity.start(this));
        mBinding.btnNavVod.setOnClickListener(v -> VodActivity.start(this, mResult.clear()));
        mBinding.btnNavKeep.setOnClickListener(v -> KeepActivity.start(this));
        mBinding.btnNavSetting.setOnClickListener(v -> SettingActivity.start(this));
        mBinding.btnSpotlightPlay.setOnClickListener(v -> {
            if (mFeaturedVod != null) onItemClick(mFeaturedVod);
        });
        mBinding.btnSpotlightSearch.setOnClickListener(v -> {
            if (mFeaturedVod != null) CollectActivity.start(getActivity(), mFeaturedVod.getVodName());
        });
        mBinding.recycler.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
            @Override
            public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
                boolean atTop = position <= 1;
                mBinding.toolbar.setVisibility(atTop ? View.VISIBLE : View.GONE);
                mBinding.categoryScroll.setVisibility(atTop && !mHomeTypes.isEmpty() ? View.VISIBLE : View.GONE);
                mBinding.spotlightCard.setVisibility(atTop && mFeaturedVod != null ? View.VISIBLE : View.GONE);
                if (mPresenter.isDelete()) setHistoryDelete(false);
            }
        });
    }

    private void showSourceManagerDialog() {
        App.execute(() -> {
            List<Config> configs = Config.getAll(0);
            String currentUrl = VodConfig.getUrl();
            String pinnedUrl = AutoSourceManager.getPinnedDefaultUrl();
            List<String> labels = new ArrayList<>();
            labels.add("↻ 立即从云端同步最新源");
            labels.add(pinnedUrl.isEmpty() ? "✓ 当前模式：自动优选健康源" : "🔄 恢复自动优选（取消默认源锁定）");
            for (Config c : configs) {
                if (c == null || c.isEmpty()) continue;
                StringBuilder sb = new StringBuilder();
                if (c.getUrl().equals(pinnedUrl)) sb.append("★ 默认 · ");
                else if (c.getUrl().equals(currentUrl)) sb.append("● 当前 · ");
                sb.append(c.getDesc());
                labels.add(sb.toString());
            }
            App.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                new MaterialAlertDialogBuilder(this)
                        .setTitle("数据源管理（点击设为默认源）")
                        .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                            if (which == 0) {
                                syncRemoteSources();
                            } else if (which == 1) {
                                AutoSourceManager.clearPinnedDefault();
                                Notify.show("已切换为自动优选模式");
                                syncRemoteSources();
                            } else {
                                int idx = which - 2;
                                if (idx >= 0 && idx < configs.size()) {
                                    Config chosen = configs.get(idx);
                                    App.execute(() -> {
                                        AutoSourceManager.pinDefaultSource(chosen);
                                        App.post(() -> {
                                            Notify.show("已设为默认源：" + chosen.getDesc());
                                            AutoSourceManager.resetFailoverCounter();
                                            initConfig();
                                        });
                                    });
                                }
                            }
                        })
                        .show();
            });
        });
    }

    private void syncRemoteSources() {
        Notify.show("正在同步最新点播、4K网盘与直播源...");
        AutoSourceManager.bootstrapIfNeeded(true, (count, activeChanged, message) -> {
            if (!message.isEmpty()) Notify.show(message);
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
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mBinding.recycler.setVerticalSpacing(ResUtil.dp2px(16));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.result.observe(this, result -> {
            mAdapter.remove("progress");
            if (mSelectedTypeId.isEmpty() && result != null && result.getTypes() != null && !result.getTypes().isEmpty()) {
                mHomeTypes = new ArrayList<>(result.getTypes());
                renderCategories();
            }
            if (result == null || result.getList().isEmpty()) {
                // Many TVBox spiders only return categories in homeContent() and put actual movies in categoryContent()!
                if (mSelectedTypeId.isEmpty() && !mHomeTypes.isEmpty()) {
                    loadCategory(mHomeTypes.get(0).getTypeId());
                    return;
                }
                if (tryNextPlayableSite()) return;
            }
            mEmptySiteRetries = 0;
            addVideo(mResult = result);
        });
    }

    private boolean tryNextPlayableSite() {
        if (mEmptySiteRetries >= 4) return false;
        List<Site> sites = VodConfig.get().getSites();
        if (sites == null || sites.size() <= 1) return false;
        int cur = sites.indexOf(getHome());
        for (int step = 1; step < sites.size(); step++) {
            Site cand = sites.get((cur + step) % sites.size());
            if (cand == null || cand.getKey().isEmpty()) continue;
            String api = cand.getApi() == null ? "" : cand.getApi();
            if (api.contains("LocalFile") || api.contains("KungFu404") || api.contains("Market") || api.contains("Push")) continue;
            mEmptySiteRetries++;
            VodConfig.get().setHome(cand);
            getVideo();
            return true;
        }
        return false;
    }

    private void setAdapter() {
        // Style 1: Only add recommend header initially; history header is inserted only when non-empty!
        mAdapter.add(R.string.home_recommend);
        mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
    }

    private void initConfig() {
        if (isLoading()) return;
        setLoading(true);
        AutoSourceManager.bootstrapIfNeeded(false, (count, activeChanged, message) -> {
            if (count > 0 && !message.isEmpty()) Notify.show(message);
            App.execute(() -> {
                Config wall = Config.wall();
                Config live = Config.live();
                Config vod = Config.vod();
                App.post(() -> {
                    WallConfig.get().init(wall);
                    LiveConfig.get().init(live).load();
                    VodConfig.get().init(vod).load(getCallback());
                });
            });
        });
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success(String result) {
                Notify.show(result);
            }

            @Override
            public void success() {
                mEmptySiteRetries = 0;
                AutoSourceManager.resetFailoverCounter();
                mBinding.progressLayout.showContent();
                checkAction(getIntent());
                getHistory();
                getVideo();
                setFocus();
                setLogo();
            }

            @Override
            public void error(String msg) {
                if (AutoSourceManager.tryFailover(this)) return;
                mBinding.progressLayout.showContent();
                mResult = Result.empty();
                Notify.show(msg);
                setFocus();
            }
        };
    }

    private void loadLive(String url) {
        // Config 读数据库移到后台线程，读完后回主线程加载直播配置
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
        App.post(() -> mBinding.title.setFocusable(true), 500);
        if (!mBinding.title.hasFocus()) mBinding.recycler.requestFocus();
    }

    private void getVideo() {
        mResult = Result.empty();
        mSelectedTypeId = "";
        int index = getRecommendIndex();
        String title = getHome().getName();
        mBinding.title.setText(title.isEmpty() ? ResUtil.getString(R.string.app_name) : title);
        if (mAdapter.size() > index) mAdapter.removeItems(index, mAdapter.size() - index);
        if (getHome().getKey().isEmpty()) return;
        mViewModel.homeContent();
        mAdapter.add("progress");
    }

    private void loadCategory(String typeId) {
        mSelectedTypeId = typeId;
        int index = getRecommendIndex();
        if (mAdapter.size() > index) mAdapter.removeItems(index, mAdapter.size() - index);
        mAdapter.add("progress");
        renderCategories();
        if (typeId.isEmpty()) {
            mViewModel.homeContent();
        } else {
            mViewModel.categoryContent(getHome().getKey(), typeId, "1", false, new HashMap<>());
        }
    }

    private void addVideo(Result result) {
        if (mSelectedTypeId.isEmpty() && result != null && result.getTypes() != null && !result.getTypes().isEmpty()) {
            mHomeTypes = new ArrayList<>(result.getTypes());
            renderCategories();
        }
        updateSpotlight(result);
        Style style = result.getStyle(getHome().getStyle());
        for (List<Vod> items : Lists.partition(result.getList(), Product.getColumn(style))) {
            ArrayObjectAdapter adapter = new ArrayObjectAdapter(new VodPresenter(this, style));
            adapter.setItems(items, null);
            mAdapter.add(new ListRow(adapter));
        }
    }

    private void renderCategories() {
        mBinding.categoryContainer.removeAllViews();
        if (mHomeTypes.isEmpty()) {
            mBinding.categoryScroll.setVisibility(View.GONE);
            return;
        }
        mBinding.categoryScroll.setVisibility(View.VISIBLE);
        addCategoryPill("推荐", "");
        int limit = Math.min(mHomeTypes.size(), 12);
        for (int i = 0; i < limit; i++) {
            Class c = mHomeTypes.get(i);
            if (c != null && c.getTypeName() != null && !c.getTypeName().isEmpty()) {
                addCategoryPill(c.getTypeName(), c.getTypeId());
            }
        }
    }

    private void addCategoryPill(String label, String typeId) {
        TextView tv = new TextView(this);
        boolean active = typeId.equals(mSelectedTypeId);
        tv.setText(label);
        tv.setTextSize(15);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setBackgroundResource(active ? R.drawable.bg_pill_active : R.drawable.bg_glass_pill);
        if (active) tv.setTextColor(Color.parseColor("#FF0B0E16"));
        else tv.setTextColor(getResources().getColorStateList(R.color.color_pill_text, getTheme()));
        int padH = ResUtil.dp2px(16);
        int padV = ResUtil.dp2px(6);
        tv.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(ResUtil.dp2px(8));
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> loadCategory(typeId));
        mBinding.categoryContainer.addView(tv);
    }

    private void updateSpotlight(Result result) {
        if (result == null || result.getList() == null || result.getList().isEmpty()) {
            mFeaturedVod = null;
            mBinding.spotlightCard.setVisibility(View.GONE);
            return;
        }
        Vod top = null;
        for (Vod item : result.getList()) {
            if (item != null && !item.isAction() && item.getVodName() != null && !item.getVodName().isEmpty()) {
                top = item;
                break;
            }
        }
        mFeaturedVod = top;
        if (top == null) {
            mBinding.spotlightCard.setVisibility(View.GONE);
            return;
        }
        mBinding.spotlightTitle.setText(top.getVodName());
        String remarks = top.getVodRemarks();
        mBinding.spotlightBadge.setText((remarks != null && !remarks.isEmpty()) ? remarks : "精选推荐");
        String siteName = getHome().getName();
        mBinding.spotlightMeta.setText((siteName.isEmpty() ? "看电影" : siteName) + " · 自动更新源正常");
        String pic = top.getVodPic();
        if (pic != null && !pic.isEmpty()) {
            // Soft ambient glow derived from vertical poster (works for 100% of sources!)
            Glide.with(this).load(UrlUtil.convert(pic)).override(64, 96).centerCrop().into(mBinding.spotlightBg);
            Glide.with(this).load(UrlUtil.convert(pic)).centerCrop().into(mBinding.spotlightPoster);
        }
        boolean atTop = mBinding.recycler.getSelectedPosition() <= 0;
        mBinding.spotlightCard.setVisibility(atTop ? View.VISIBLE : View.GONE);
    }

    private ListRow getFuncRow() {
        ArrayObjectAdapter adapter = new ArrayObjectAdapter(new FuncPresenter(this));
        adapter.add(Func.create(R.string.home_vod));
        adapter.add(Func.create(R.string.home_live));
        adapter.add(Func.create(R.string.home_search));
        adapter.add(Func.create(R.string.home_keep));
        adapter.add(Func.create(R.string.home_push));
        adapter.add(Func.create(R.string.home_cast));
        adapter.add(Func.create(R.string.home_setting));
        return new ListRow(adapter);
    }

    private void getHistory() {
        getHistory(false);
    }

    private void getHistory(boolean renew) {
        // 获取所有视频源的观看记录（最近60天）移到后台线程，避免主线程访问 Room
        App.execute(() -> {
            List<History> items = History.getAll();
            List<com.fongmi.android.tv.bean.History> allInDb = com.fongmi.android.tv.db.AppDatabase.get().getHistoryDao().findAllRecent(0);
            App.post(() -> {
                com.github.catvod.utils.Logger.d("HomeActivity: 获取观看记录，共 " + items.size() + " 条");
                if (items.size() < allInDb.size()) {
                    com.github.catvod.utils.Logger.w("HomeActivity: 有 " + (allInDb.size() - items.size()) + " 条记录因为时间过滤被隐藏");
                }
                for (History h : items) {
                    com.github.catvod.utils.Logger.d("HomeActivity: 记录 - " + h.getVodName() +
                            " (cid=" + h.getCid() +
                            ", createTime=" + h.getCreateTime() + ")");
                }
                int historyHeaderIdx = getHistoryHeaderIndex();
                if (items.isEmpty()) {
                    if (historyHeaderIdx != -1) {
                        // Remove both row and header
                        if (historyHeaderIdx + 1 < mAdapter.size() && mAdapter.get(historyHeaderIdx + 1) instanceof ListRow) {
                            mAdapter.removeItems(historyHeaderIdx, 2);
                        } else {
                            mAdapter.removeItems(historyHeaderIdx, 1);
                        }
                    }
                } else {
                    if (renew) mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
                    if (historyHeaderIdx == -1) {
                        mAdapter.add(0, R.string.home_history);
                        mAdapter.add(1, new ListRow(mHistoryAdapter));
                    } else if (renew) {
                        mAdapter.replace(historyHeaderIdx + 1, new ListRow(mHistoryAdapter));
                    }
                    mHistoryAdapter.setItems(items, null);
                }
                // 显示上次播放弹窗
                checkLastWatchDialog(items);
            });
        });
    }
    
    private void checkLastWatchDialog(List<History> items) {
        if (!items.isEmpty() && App.isAppJustLaunched()) {
            App.setAppLaunched();
            LastWatchToast.create(this, items.get(0)).show();
        }
    }

    private void setHistoryDelete(boolean delete) {
        mPresenter.setDelete(delete);
        mHistoryAdapter.notifyArrayItemRangeChanged(0, mHistoryAdapter.size());
    }

    private void clearHistory() {
        int h = getHistoryHeaderIndex();
        if (h != -1) {
            if (h + 1 < mAdapter.size() && mAdapter.get(h + 1) instanceof ListRow) mAdapter.removeItems(h, 2);
            else mAdapter.removeItems(h, 1);
        }
        App.execute(() -> History.delete(VodConfig.getCid()));
        mPresenter.setDelete(false);
        mHistoryAdapter.clear();
    }

    private int getHistoryHeaderIndex() {
        for (int i = 0; i < mAdapter.size(); i++) if (mAdapter.get(i).equals(R.string.home_history)) return i;
        return -1;
    }

    private int getHistoryIndex() {
        int h = getHistoryHeaderIndex();
        return h == -1 ? -1 : h + 1;
    }

    private int getRecommendIndex() {
        for (int i = 0; i < mAdapter.size(); i++) if (mAdapter.get(i).equals(R.string.home_recommend)) return i + 1;
        return -1;
    }

    private boolean isLoading() {
        return loading;
    }

    private void setLoading(boolean loading) {
        this.loading = loading;
    }

    private void setLogo() {
        Config config = VodConfig.get().getConfig();
        if (config == null) return;
        Glide.with(App.get()).load(UrlUtil.convert(config.getLogo())).circleCrop().override(Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL).listener(getListener()).into(mBinding.logo);
    }

    private RequestListener<Drawable> getListener() {
        return new RequestListener<>() {
            @Override
            public boolean onLoadFailed(@Nullable GlideException e, Object model, @NonNull Target<Drawable> target, boolean isFirstResource) {
                mBinding.logo.setVisibility(View.GONE);
                return false;
            }

            @Override
            public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model, Target<Drawable> target, @NonNull DataSource dataSource, boolean isFirstResource) {
                mBinding.logo.setVisibility(View.VISIBLE);
                return false;
            }
        };
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        super.onRefreshEvent(event);
        switch (event.getType()) {
            case CONFIG:
                setLogo();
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
                // 扫码同步成功，显示提示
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

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) mViewModel.action(getHome().getKey(), item.getAction());
        else if (getHome().isIndex()) CollectActivity.start(getActivity(), item.getVodName());
        else VideoActivity.start(this, getHome().getKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    @Override
    public boolean onLongClick(Vod item) {
        CollectActivity.start(this, item.getVodName());
        return true;
    }

    @Override
    public void onItemClick(History item) {
        if (!VodConfig.get().hasSite(item.getSiteKey())) {
            Notify.show(R.string.history_site_missing);
            return;
        }
        VideoActivity.start(this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    @Override
    public void onItemDelete(History item) {
        App.execute(item::delete);
        mHistoryAdapter.remove(item);
        if (mHistoryAdapter.size() > 0) return;
        mAdapter.removeItems(getHistoryIndex(), 1);
        mPresenter.setDelete(false);
    }

    @Override
    public boolean onLongClick() {
        if (mPresenter.isDelete()) clearHistory();
        else setHistoryDelete(true);
        return true;
    }

    @Override
    public void showDialog() {
        SiteDialog.create(this).show();
    }

    @Override
    public void onRefresh() {
        getVideo();
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
        getVideo();
    }

    @Override
    public void onChanged() {
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (KeyUtil.isMenuKey(event)) showDialog();
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mClock.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mClock.stop();
    }

    @Override
    protected boolean handleBack() {
        return true;
    }

    @Override
    protected void onBackPress() {
        if (mBinding.progressLayout.isProgress()) {
            mBinding.progressLayout.showContent();
        } else if (mPresenter.isDelete()) {
            setHistoryDelete(false);
        } else if (mBinding.recycler.getSelectedPosition() != 0) {
            mBinding.recycler.scrollToPosition(0);
        } else {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        WallConfig.get().clear();
        LiveConfig.get().clear();
        VodConfig.get().clear();
        OkHttp.get().clear();
        AppDatabase.backup();
        Server.get().stop();
        Source.get().exit();
        super.onDestroy();
    }
}