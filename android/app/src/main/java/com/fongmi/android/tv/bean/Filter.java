package com.fongmi.android.tv.bean;

import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.utils.FilterText;
import com.github.catvod.utils.Trans;
import com.google.common.base.Predicates;
import com.google.common.collect.Iterables;
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Filter implements Parcelable {

    @SerializedName("key")
    private String key;
    @SerializedName("name")
    private String name;
    @SerializedName("init")
    private String init;
    @SerializedName("value")
    private List<Value> value;

    public static Filter objectFrom(JsonElement element) {
        return App.gson().fromJson(element, Filter.class);
    }

    public static List<Filter> arrayFrom(String result) {
        Type listType = new TypeToken<List<Filter>>() {}.getType();
        List<Filter> items = App.gson().fromJson(result, listType);
        return items == null ? Collections.emptyList() : items;
    }

    public Filter() {
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return TextUtils.isEmpty(name) ? "" : name;
    }

    public String getInit() {
        return init;
    }

    public List<Value> getValue() {
        return value == null ? Collections.emptyList() : value;
    }

    public String setActivated(String v) {
        int index = getValue().indexOf(new Value(v));
        if (index != -1) getValue().get(index).setActivated(true);
        return v;
    }

    public Filter check() {
        Iterables.removeIf(getValue(), Predicates.isNull());
        split();
        return this;
    }

    /** 除“全部”外只有一个选项，而且是一整串时，拆成单个选项 */
    private void split() {
        Value target = null;
        for (Value item : getValue()) {
            if (FilterText.isAll(item.getN())) continue;
            if (target != null) return;
            target = item;
        }
        List<String[]> parts = target == null ? null : FilterText.split(target.getN(), target.getV());
        if (parts == null) return;
        List<Value> items = new ArrayList<>();
        for (Value item : value) {
            if (item != target) items.add(item);
            else for (String[] part : parts) if (items.isEmpty() || !FilterText.isAll(part[0])) items.add(new Value(part[0], part[1]));
        }
        // 默认值如果就是那一整串，等于没有限制
        if (init != null && init.equals(target.getV())) init = null;
        value = items;
    }

    /** 除了“全部”之外还有没有可选的内容 */
    public boolean hasOption() {
        for (Value item : getValue()) if (!item.getV().isEmpty() && !FilterText.isAll(item.getN().isEmpty() ? item.getV() : item.getN())) return true;
        return false;
    }

    public Filter trans() {
        if (Trans.pass()) return this;
        for (Value value : getValue()) value.trans();
        return this;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(this.key);
        dest.writeString(this.name);
        dest.writeString(this.init);
        dest.writeList(this.value);
    }

    protected Filter(Parcel in) {
        this.key = in.readString();
        this.name = in.readString();
        this.init = in.readString();
        this.value = new ArrayList<>();
        in.readList(this.value, Value.class.getClassLoader());
    }

    public static final Creator<Filter> CREATOR = new Creator<>() {
        @Override
        public Filter createFromParcel(Parcel source) {
            return new Filter(source);
        }

        @Override
        public Filter[] newArray(int size) {
            return new Filter[size];
        }
    };
}
