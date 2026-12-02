package com.quickime;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * 自定义快捷短语的本地存储。
 * settings 界面和输入法服务共用同一个 SharedPreferences 文件。
 */
public class PhraseStore {
    private static final String PREF_NAME = "quickime_prefs";
    private static final String KEY_PHRASES = "phrases_v1";

    private static final String[] DEFAULT_PHRASES = {
            "计算机与人工智能学院",
            "你好",
            "谢谢",
            "稍等，我马上回复"
    };

    private final SharedPreferences prefs;
    private final List<String> phrases = new ArrayList<>();

    public PhraseStore(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        reload();
    }

    /** 重新从磁盘读取。设置页改动后调用，保证输入法下次打开就是最新的。 */
    public void reload() {
        phrases.clear();
        String raw = prefs.getString(KEY_PHRASES, null);
        if (raw == null) {
            // 首次启动：给几个示例，用户可以在设置里删掉
            for (String p : DEFAULT_PHRASES) {
                phrases.add(p);
            }
            return;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "");
                if (!s.isEmpty()) {
                    phrases.add(s);
                }
            }
        } catch (Exception ignored) {
            // 存储损坏时留空，不强行塞默认值，避免覆盖用户意图
        }
    }

    public List<String> all() {
        return phrases;
    }

    public void save() {
        JSONArray arr = new JSONArray();
        for (String p : phrases) {
            arr.put(p);
        }
        prefs.edit().putString(KEY_PHRASES, arr.toString()).apply();
    }

    public void add(String phrase) {
        if (phrase == null) {
            return;
        }
        String value = phrase.trim();
        if (value.isEmpty() || phrases.contains(value)) {
            return;
        }
        phrases.add(value);
        save();
    }

    public void update(int index, String phrase) {
        if (index < 0 || index >= phrases.size() || phrase == null) {
            return;
        }
        String value = phrase.trim();
        if (value.isEmpty()) {
            return;
        }
        phrases.set(index, value);
        save();
    }

    public void remove(int index) {
        if (index < 0 || index >= phrases.size()) {
            return;
        }
        phrases.remove(index);
        save();
    }

    /** 上移一位，返回是否真的移动了。 */
    public boolean moveUp(int index) {
        if (index <= 0 || index >= phrases.size()) {
            return false;
        }
        String item = phrases.remove(index);
        phrases.add(index - 1, item);
        save();
        return true;
    }

    /** 下移一位，返回是否真的移动了。 */
    public boolean moveDown(int index) {
        if (index < 0 || index >= phrases.size() - 1) {
            return false;
        }
        String item = phrases.remove(index);
        phrases.add(index + 1, item);
        save();
        return true;
    }
}
