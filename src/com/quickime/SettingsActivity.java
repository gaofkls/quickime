package com.quickime;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 快捷短语管理界面：新增、编辑、上移、下移、删除。 */
public class SettingsActivity extends Activity {

    private PhraseStore store;
    private LinearLayout listContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 不用系统 ActionBar，标题自己画，避免顶部空间被挤压
        try {
            getActionBar().hide();
        } catch (Exception ignored) {
        }
        setTitle("快输输入法 · 短语设置");

        store = new PhraseStore(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFFF5F6F8);
        scroll.setPadding(0, 0, 0, dp(24));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        TextView title = new TextView(this);
        title.setText("快输输入法 · 短语设置");
        title.setTextSize(18);
        title.setTextColor(0xFF1F2329);
        title.setPadding(0, 0, 0, dp(8));
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView intro = new TextView(this);
        intro.setText("这里的短语会显示在键盘上方，点一下就填入输入框。\n用 ↑ ↓ 调整顺序，用 ✕ 删除。");
        intro.setTextSize(13);
        intro.setTextColor(0xFF6B7280);
        intro.setPadding(0, 0, 0, dp(12));
        root.addView(intro, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button add = new Button(this);
        add.setText("＋ 添加短语");
        add.setOnClickListener(v -> showAddDialog());
        root.addView(add, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(0, dp(12), 0, 0);
        root.addView(listContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tip = new TextView(this);
        tip.setText("启用方法：系统设置 → 更多设置 → 键盘/输入法 → 启用「快输输入法」并切换。");
        tip.setTextSize(12);
        tip.setTextColor(0xFF8A9099);
        tip.setPadding(0, dp(24), 0, 0);
        root.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        renderList();
    }

    private void renderList() {
        listContainer.removeAllViews();
        List<String> phrases = store.all();
        for (int i = 0; i < phrases.size(); i++) {
            listContainer.addView(createRow(i, phrases.get(i)), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (phrases.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有短语，点上面的「＋ 添加短语」开始。");
            empty.setTextColor(0xFF8A9099);
            empty.setPadding(dp(12), dp(20), dp(12), dp(20));
            listContainer.addView(empty);
        }
    }

    private android.view.View createRow(final int position, String phrase) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(0xFFFFFF);
        row.setPadding(dp(12), dp(6), dp(6), dp(6));

        TextView text = new TextView(this);
        text.setText(phrase);
        text.setTextSize(16);
        text.setTextColor(0xFF1F2329);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setOnClickListener(v -> showEditDialog(position));
        row.addView(text, new LinearLayout.LayoutParams(0, dp(44), 1f));

        row.addView(makeAction("↑", position, 0), new LinearLayout.LayoutParams(dp(38), dp(38)));
        row.addView(makeAction("↓", position, 1), new LinearLayout.LayoutParams(dp(38), dp(38)));
        row.addView(makeAction("✕", position, 2), new LinearLayout.LayoutParams(dp(38), dp(38)));
        return row;
    }

    /** action: 0=上移 1=下移 2=删除 */
    private TextView makeAction(String label, final int position, final int action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(18);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(action == 2 ? 0xFFD32F2F : 0xFF2E7CF6);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0xFFF3F4F6);
        drawable.setCornerRadius(dp(8));
        button.setBackground(drawable);
        button.setOnClickListener(v -> {
            if (action == 0) {
                store.moveUp(position);
            } else if (action == 1) {
                store.moveDown(position);
            } else {
                store.remove(position);
            }
            renderList();
        });
        return button;
    }

    private void showAddDialog() {
        final android.widget.EditText edit = new android.widget.EditText(this);
        edit.setHint("要快速填充的文字");
        edit.setSingleLine(true);
        edit.setPadding(dp(16), dp(12), dp(16), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("新增短语")
                .setView(edit)
                .setPositiveButton("添加", (dialog, which) -> {
                    store.add(edit.getText().toString());
                    renderList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showEditDialog(final int position) {
        final android.widget.EditText edit = new android.widget.EditText(this);
        edit.setText(store.all().get(position));
        edit.setSingleLine(true);
        edit.setPadding(dp(16), dp(12), dp(16), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("编辑短语")
                .setView(edit)
                .setPositiveButton("保存", (dialog, which) -> {
                    store.update(position, edit.getText().toString());
                    renderList();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
