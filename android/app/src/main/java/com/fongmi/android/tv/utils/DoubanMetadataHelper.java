package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import com.github.catvod.net.OkHttp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 轻量豆瓣影片元数据补全器（用于右侧详情抽屉）。
 * 补齐上映年份、片长、评分、地区、类型、导演、演员与简介，超短 4.5s 超时绝不卡顿。
 */
public class DoubanMetadataHelper {

    private static final Pattern DOUBAN_ID = Pattern.compile("\\b(\\d{6,10})\\b");
    private static final String UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    public static class Info {
        public String rate = "";
        public String year = "";
        public String duration = "";
        public String region = "";
        public String types = "";
        public String directors = "";
        public String actors = "";
        public String intro = "";

        public boolean isUseful() {
            return !TextUtils.isEmpty(directors) || !TextUtils.isEmpty(actors) || !TextUtils.isEmpty(year) || !TextUtils.isEmpty(intro);
        }
    }

    public static Info fetch(String vodId, String vodName) {
        try {
            String subjectId = extractNumericId(vodId);
            if (TextUtils.isEmpty(subjectId) && !TextUtils.isEmpty(vodName)) {
                subjectId = searchSubjectId(vodName);
            }
            if (TextUtils.isEmpty(subjectId)) return null;

            Info info = fetchSubjectAbstract(subjectId);
            if (info == null) info = new Info();
            // Try rexxar for full plot intro if intro is still empty
            if (TextUtils.isEmpty(info.intro)) {
                enrichFromRexxar(subjectId, info);
            }
            return info.isUseful() ? info : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String extractNumericId(String vodId) {
        if (TextUtils.isEmpty(vodId)) return "";
        Matcher m = DOUBAN_ID.matcher(vodId);
        return m.find() ? m.group(1) : "";
    }

    private static String searchSubjectId(String title) {
        try {
            // Clean year suffix or brackets from title for better hit rate
            String clean = title.replaceAll("\\s*\\(?\\d{4}\\)?$", "").replaceAll("[\\[\\]【】]", " ").trim();
            if (clean.isEmpty()) return "";
            String url = "https://movie.douban.com/j/subject_suggest?q=" + URLEncoder.encode(clean, StandardCharsets.UTF_8.name());
            String body = httpGet(url, "https://movie.douban.com/");
            if (TextUtils.isEmpty(body)) return "";
            JSONArray arr = new JSONArray(body);
            if (arr.length() > 0) {
                return arr.getJSONObject(0).optString("id", "");
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static Info fetchSubjectAbstract(String subjectId) {
        try {
            String url = "https://movie.douban.com/j/subject_abstract?subject_id=" + subjectId;
            String body = httpGet(url, "https://movie.douban.com/subject/" + subjectId + "/");
            if (TextUtils.isEmpty(body)) return null;
            JSONObject root = new JSONObject(body);
            JSONObject sub = root.optJSONObject("subject");
            if (sub == null) return null;

            Info info = new Info();
            info.rate = sub.optString("rate", "").trim();
            info.year = sub.optString("release_year", "").trim();
            info.duration = sub.optString("duration", "").trim();
            info.region = sub.optString("region", "").trim();
            info.types = joinArray(sub.optJSONArray("types"), " / ", 4);
            info.directors = joinArray(sub.optJSONArray("directors"), " / ", 4);
            info.actors = joinArray(sub.optJSONArray("actors"), " / ", 8);
            JSONObject sc = sub.optJSONObject("short_comment");
            if (sc != null) {
                String c = sc.optString("content", "").trim();
                if (!c.isEmpty()) info.intro = c;
            }
            return info;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void enrichFromRexxar(String subjectId, Info info) {
        try {
            String url = "https://m.douban.com/rexxar/api/v2/movie/" + subjectId;
            String body = httpGet(url, "https://m.douban.com/movie/subject/" + subjectId + "/");
            if (TextUtils.isEmpty(body)) return;
            JSONObject obj = new JSONObject(body);
            String intro = obj.optString("intro", "").trim();
            if (!intro.isEmpty()) info.intro = intro;
            if (TextUtils.isEmpty(info.year)) info.year = obj.optString("year", "").trim();
            if (TextUtils.isEmpty(info.duration)) info.duration = joinArray(obj.optJSONArray("durations"), " / ", 1);
            if (TextUtils.isEmpty(info.region)) info.region = joinArray(obj.optJSONArray("countries"), " / ", 2);
            if (TextUtils.isEmpty(info.types)) info.types = joinArray(obj.optJSONArray("genres"), " / ", 4);
            if (TextUtils.isEmpty(info.rate)) {
                JSONObject r = obj.optJSONObject("rating");
                if (r != null) {
                    double v = r.optDouble("value", 0.0);
                    if (v > 0.1) info.rate = String.valueOf(v);
                }
            }
            if (TextUtils.isEmpty(info.directors)) info.directors = joinNamedArray(obj.optJSONArray("directors"), 4);
            if (TextUtils.isEmpty(info.actors)) info.actors = joinNamedArray(obj.optJSONArray("actors"), 8);
        } catch (Throwable ignored) {
        }
    }

    private static String httpGet(String url, String referer) {
        try {
            OkHttpClient client = OkHttp.client(4500);
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Referer", referer)
                    .build();
            try (Response res = client.newCall(req).execute()) {
                if (!res.isSuccessful() || res.body() == null) return "";
                return res.body().string();
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String joinArray(JSONArray arr, String sep, int max) {
        if (arr == null || arr.length() == 0) return "";
        List<String> list = new ArrayList<>();
        int lim = Math.min(arr.length(), max);
        for (int i = 0; i < lim; i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty()) list.add(s);
        }
        return TextUtils.join(sep, list);
    }

    private static String joinNamedArray(JSONArray arr, int max) {
        if (arr == null || arr.length() == 0) return "";
        List<String> list = new ArrayList<>();
        int lim = Math.min(arr.length(), max);
        for (int i = 0; i < lim; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                String n = o.optString("name", "").trim();
                if (!n.isEmpty()) list.add(n);
            }
        }
        return TextUtils.join(" / ", list);
    }
}
