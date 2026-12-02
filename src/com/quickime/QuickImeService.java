package com.quickime;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 快输输入法：中英文键盘 + 候选栏一键填充自定义短语。 */
public class QuickImeService extends InputMethodService {

    private static final int BG_KEYBOARD = 0xFFE8EAED;
    private static final int BG_KEY = 0xFFFFFFFF;
    private static final int BG_FUNCTION = 0xFFD5D9DF;
    private static final int BG_ACTIVE = 0xFF2E7CF6;
    private static final int BG_BAR = 0xFFF5F6F8;
    private static final int TEXT_DARK = 0xFF1F2329;

    // 数字行常驻，任何模式下都能直接输入数字
    private static final String[] NUMBER_ROW = {
            "1", "2", "3", "4", "5", "6", "7", "8", "9", "0"
    };

    private static final String[][] LETTER_ROWS = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL"}
    };

    private static final String[][] SYMBOL_ROWS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "=", "/", "\\", "(", ")", "@", "#", "$", "_"},
            {"SYM", "\"", "'", ":", ";", ",", ".", "?", "!", "DEL"}
    };

    private PhraseStore phraseStore;
    private PinyinEngine pinyinEngine;

    private FlowLayout phraseBarInner;
    private ScrollView phraseScroll;
    private LinearLayout candidateBarInner;
    private LinearLayout keyboardArea;
    private TextView btnShift;
    private TextView btnZhEn;
    private TextView btnSym;
    private TextView btnEnter;

    private final StringBuilder composing = new StringBuilder();
    private boolean englishMode = false;
    private boolean shifted = false;
    private boolean symbolMode = false;
    private int enterAction = EditorInfo.IME_ACTION_UNSPECIFIED;

    private final List<TextView> letterKeys = new ArrayList<>();

    private final Handler deleteHandler = new Handler(Looper.getMainLooper());
    private final Runnable repeatDelete = new Runnable() {
        @Override
        public void run() {
            handleDelete();
            deleteHandler.postDelayed(this, 75);
        }
    };

    @Override
    public View onCreateInputView() {
        if (phraseStore == null) {
            phraseStore = new PhraseStore(this);
            pinyinEngine = new PinyinEngine(this);
        }
        return buildView();
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        enterAction = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (btnEnter != null) {
            btnEnter.setText(enterLabel(enterAction));
        }
        phraseStore.reload();
        renderPhraseBar();
        renderCandidates();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (composing.length() > 0) {
            composing.setLength(0);
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                ic.finishComposingText();
            }
        }
    }

    // ---------------------------------------------------------------- 构建 UI

    private View buildView() {
        LinearLayout root = vertical(this);
        root.setBackgroundColor(BG_KEYBOARD);
        // 底部功能行上移，避开系统导航栏/手势条。
        // 输入法窗口未必分发 insets，所以先设固定留白兜底，再在 listener 里取较大值。
        root.setPadding(0, 0, 0, dp(28));
        root.setFitsSystemWindows(true);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int bottom;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                bottom = insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
            } else {
                bottom = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(0, 0, 0, Math.max(bottom, 0) + dp(16));
            return insets;
        });

        // 顶部：快捷短语区（自动换行，全部显示）+ 右上角设置按钮
        LinearLayout phraseBar = vertical(this);
        phraseBar.setBackgroundColor(BG_BAR);
        phraseBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        TextView settings = makeKey("⚙ 设置短语", BG_FUNCTION, TEXT_DARK, dp(13));
        settings.setOnClickListener(v -> openSettings());
        phraseBar.addView(settings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        phraseScroll = new ScrollView(this);
        phraseScroll.setVerticalScrollBarEnabled(false);
        phraseBarInner = new FlowLayout(this);
        phraseBarInner.setPadding(0, dp(4), 0, 0);
        phraseScroll.addView(phraseBarInner);
        // 初始给一个高度，随后按实际内容测量：短语少时全部铺开，多时本区域内部滚动
        phraseBar.addView(phraseScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(80)));
        root.addView(phraseBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 拼音候选栏（没有拼音输入时自动隐藏）
        HorizontalScrollView candidateScroller = new HorizontalScrollView(this);
        candidateScroller.setHorizontalScrollBarEnabled(false);
        candidateBarInner = horizontal(this);
        candidateScroller.addView(candidateBarInner);
        candidateScroller.setBackgroundColor(BG_KEYBOARD);
        root.addView(candidateScroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        keyboardArea = vertical(this);
        keyboardArea.setPadding(dp(4), dp(2), dp(4), dp(6));
        renderKeyboard();
        root.addView(keyboardArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        renderPhraseBar();
        renderCandidates();
        return root;
    }

    private void renderKeyboard() {
        deleteHandler.removeCallbacks(repeatDelete);
        keyboardArea.removeAllViews();
        letterKeys.clear();

        // 常驻数字行
        LinearLayout numberLine = horizontal(this);
        for (String digit : NUMBER_ROW) {
            TextView view = makeKey(digit, BG_KEY, TEXT_DARK, dp(17));
            view.setOnClickListener(v -> commitDigit(digit));
            numberLine.addView(view, new LinearLayout.LayoutParams(
                    0, dp(42), 1f));
        }
        keyboardArea.addView(numberLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String[][] rows = symbolMode ? SYMBOL_ROWS : LETTER_ROWS;
        for (String[] row : rows) {
            LinearLayout line = horizontal(this);
            for (String key : row) {
                TextView view;
                if ("SHIFT".equals(key)) {
                    view = btnShift = makeKey(shifted ? "⇧" : "⇧", BG_FUNCTION, TEXT_DARK, dp(18));
                    view.setOnClickListener(v -> {
                        shifted = !shifted;
                        view.setBackgroundColor(shifted ? BG_ACTIVE : BG_FUNCTION);
                        view.setTextColor(shifted ? Color.WHITE : TEXT_DARK);
                        refreshLetterLabels();
                    });
                    view.setBackgroundColor(shifted ? BG_ACTIVE : BG_FUNCTION);
                    view.setTextColor(shifted ? Color.WHITE : TEXT_DARK);
                } else if ("DEL".equals(key)) {
                    view = makeKey("⌫", BG_FUNCTION, TEXT_DARK, dp(20));
                    bindRepeatDelete(view);
                } else if ("SYM".equals(key)) {
                    view = makeKey("ABC", BG_FUNCTION, TEXT_DARK, dp(14));
                    view.setOnClickListener(v -> {
                        symbolMode = false;
                        renderKeyboard();
                    });
                } else {
                    view = makeKey(displayLetter(key), BG_KEY, TEXT_DARK, dp(19));
                    final String value = key;
                    view.setOnClickListener(v -> onCharacter(value));
                    letterKeys.add(view);
                }
                line.addView(view, new LinearLayout.LayoutParams(
                        0, dp(46), keyWeight(key)));
            }
            keyboardArea.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // 功能行：中/英、符号、空格、回车
        LinearLayout line = horizontal(this);

        btnZhEn = makeKey(englishMode ? "英文" : "中文", BG_FUNCTION, TEXT_DARK, dp(14));
        btnZhEn.setOnClickListener(v -> {
            englishMode = !englishMode;
            clearComposing();
            btnZhEn.setText(englishMode ? "英文" : "中文");
            renderCandidates();
        });
        line.addView(btnZhEn, weight(1.3f));

        btnSym = makeKey(symbolMode ? "ABC" : "符", BG_FUNCTION, TEXT_DARK, dp(14));
        btnSym.setOnClickListener(v -> {
            symbolMode = !symbolMode;
            renderKeyboard();
        });
        line.addView(btnSym, weight(1f));

        TextView space = makeKey("空格", BG_KEY, TEXT_DARK, dp(14));
        space.setOnClickListener(v -> handleSpace());
        line.addView(space, weight(4f));

        btnEnter = makeKey(enterLabel(enterAction), BG_ACTIVE, Color.WHITE, dp(14));
        btnEnter.setOnClickListener(v -> handleEnter());
        line.addView(btnEnter, weight(1.8f));

        keyboardArea.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, dp(46), w);
    }

    private float keyWeight(String key) {
        return key.length() > 1 ? 1.35f : 1f;
    }

    private void renderPhraseBar() {
        if (phraseBarInner == null) {
            return;
        }
        phraseBarInner.removeAllViews();
        List<String> phrases = phraseStore.all();
        if (phrases.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText("点上方「设置短语」添加快捷短语");
            hint.setTextColor(0xFF8A9099);
            hint.setTextSize(dp(13));
            hint.setGravity(Gravity.CENTER_VERTICAL);
            hint.setPadding(dp(8), 0, dp(8), 0);
            phraseBarInner.addView(hint, new FlowLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        } else {
            for (String phrase : phrases) {
                TextView chip = makeKey(phrase, Color.WHITE, TEXT_DARK, dp(13));
                chip.setSingleLine(true);
                chip.setPadding(dp(10), 0, dp(10), 0);
                chip.setOnClickListener(v -> commitPhrase(phrase));
                FlowLayout.LayoutParams lp = new FlowLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
                lp.setMargins(0, 0, dp(6), dp(4));
                phraseBarInner.addView(chip, lp);
            }
        }
        resizePhraseArea();
    }

    /** 短语区高度随内容增长，最多约 4 行，再多才在区域内滚动。 */
    private void resizePhraseArea() {
        if (phraseScroll == null) {
            return;
        }
        phraseScroll.post(() -> {
            int width = phraseScroll.getWidth();
            if (width <= 0) {
                return;
            }
            phraseBarInner.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.UNSPECIFIED);
            int height = Math.min(phraseBarInner.getMeasuredHeight(), dp(148));
            ViewGroup.LayoutParams lp = phraseScroll.getLayoutParams();
            if (lp.height != height) {
                lp.height = height;
                phraseScroll.setLayoutParams(lp);
            }
        });
    }

    private void renderCandidates() {
        if (candidateBarInner == null) {
            return;
        }
        candidateBarInner.removeAllViews();
        if (composing.length() == 0 || englishMode) {
            return;
        }
        String text = composing.toString();
        List<PinyinEngine.Candidate> candidates = pinyinEngine.candidates(text, 30);
        for (final PinyinEngine.Candidate candidate : candidates) {
            TextView chip = makeKey(candidate.word, Color.WHITE, TEXT_DARK, dp(15));
            chip.setSingleLine(true);
            chip.setPadding(dp(12), 0, dp(12), 0);
            chip.setOnClickListener(v -> commitCandidate(candidate.word, candidate.consume));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            lp.setMargins(0, 0, dp(4), 0);
            candidateBarInner.addView(chip, lp);
        }
    }

    // ---------------------------------------------------------------- 输入逻辑

    private void onCharacter(String key) {
        if (englishMode || symbolMode) {
            String value = shifted && key.length() == 1
                    ? key.toUpperCase() : key;
            commit(value);
            if (shifted) {
                shifted = false;
                if (btnShift != null) {
                    btnShift.setBackgroundColor(BG_FUNCTION);
                    btnShift.setTextColor(TEXT_DARK);
                }
                refreshLetterLabels();
            }
        } else {
            // 中文模式：字母进入拼音缓冲区
            composing.append(key.toLowerCase());
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                ic.setComposingText(composing.toString(), 1);
            }
            renderCandidates();
        }
    }

    private void commitDigit(String digit) {
        // 中文拼音缓冲中若还有未上屏内容，先把首个候选上屏，再输入数字
        if (composing.length() > 0) {
            List<PinyinEngine.Candidate> candidates = pinyinEngine.candidates(composing.toString(), 1);
            PinyinEngine.Candidate first = candidates.get(0);
            commitCandidate(first.word, first.consume);
        }
        commit(digit);
    }

    /** 删除键：点一下删一个，按住超过 0.4 秒后连续删除，松手停止。 */
    private void bindRepeatDelete(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getAction();
            if (action == MotionEvent.ACTION_DOWN) {
                handleDelete();
                deleteHandler.postDelayed(repeatDelete, 400);
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                deleteHandler.removeCallbacks(repeatDelete);
            }
            return true;
        });
    }

    private void handleDelete() {
        if (composing.length() > 0) {
            composing.deleteCharAt(composing.length() - 1);
            if (composing.length() == 0) {
                clearComposing();
            } else {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) {
                    ic.setComposingText(composing.toString(), 1);
                }
            }
            renderCandidates();
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            ic.deleteSurroundingText(1, 0);
        }
    }

    private void handleSpace() {
        if (!englishMode && !symbolMode && composing.length() > 0) {
            List<PinyinEngine.Candidate> candidates = pinyinEngine.candidates(composing.toString(), 1);
            PinyinEngine.Candidate first = candidates.get(0);
            commitCandidate(first.word, first.consume);
            return;
        }
        commit(" ");
    }

    private void handleEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            return;
        }
        if (enterAction != EditorInfo.IME_ACTION_UNSPECIFIED
                && enterAction != EditorInfo.IME_ACTION_NONE
                && enterAction != EditorInfo.IME_ACTION_DONE) {
            ic.performEditorAction(enterAction);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    private void commitPhrase(String phrase) {
        if (composing.length() > 0) {
            clearComposing();
        }
        commit(phrase);
    }

    private void commitCandidate(String word, int consume) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            ic.setComposingText("", 1);
            ic.commitText(word, 1);
        }
        // 只消耗掉已选中的拼音，剩余拼音继续留在缓冲区供继续选择
        int count = Math.min(Math.max(consume, 0), composing.length());
        composing.delete(0, count);
        if (composing.length() == 0) {
            if (ic != null) {
                ic.finishComposingText();
            }
        } else if (ic != null) {
            ic.setComposingText(composing.toString(), 1);
        }
        renderCandidates();
    }

    private void commit(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            ic.commitText(text, 1);
        }
    }

    private void clearComposing() {
        composing.setLength(0);
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            ic.finishComposingText();
        }
    }

    private void refreshLetterLabels() {
        for (TextView view : letterKeys) {
            String text = view.getText().toString();
            if (text.length() == 1) {
                view.setText(shifted ? text.toUpperCase() : text.toLowerCase());
            }
        }
    }

    private String displayLetter(String key) {
        return shifted ? key.toUpperCase() : key;
    }

    private void openSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private String enterLabel(int action) {
        switch (action) {
            case EditorInfo.IME_ACTION_SEARCH:
                return "搜索";
            case EditorInfo.IME_ACTION_SEND:
                return "发送";
            case EditorInfo.IME_ACTION_GO:
                return "前往";
            case EditorInfo.IME_ACTION_NEXT:
                return "下一项";
            case EditorInfo.IME_ACTION_DONE:
                return "完成";
            default:
                return "回车";
        }
    }

    // ---------------------------------------------------------------- 小工具

    private LinearLayout vertical(android.content.Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal(android.content.Context ctx) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    private TextView makeKey(String text, int background, int textColor, float textSizePx) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(textColor);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textSizePx);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(background);
        drawable.setCornerRadius(dp(8));
        drawable.setStroke(1, 0xFFD9DDE3);
        view.setBackground(drawable);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        lp.setMargins(dp(3), 0, dp(3), 0);
        view.setLayoutParams(lp);
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
