package com.example.mt5quicktrade;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/**
 * Read-only MT5 observer. Captures visible text and UI structure for reliable
 * screen/position parsing. It intentionally never clicks or submits trades.
 */
public class TradeAccessibilityService extends AccessibilityService {
    public static final String ACTION_MT5_SCREEN = "com.example.mt5quicktrade.MT5_SCREEN";
    public static final String EXTRA_STATUS = "status";
    private static final String MT5_PACKAGE = "net.metaquotes.metatrader5";
    private long lastPublish;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null ||
                !MT5_PACKAGE.equals(event.getPackageName().toString())) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastPublish < 350) return;
        lastPublish = now;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        StringBuilder text = new StringBuilder();
        StringBuilder tree = new StringBuilder();
        if (root != null) {
            collect(root, text, tree, 0);
            root.recycle();
        }

        String raw = text.toString();
        String page = classifyPage(event, raw);
        String detail = raw.isEmpty() ? "未读取到可见文字" : raw;
        if (detail.length() > 1100) detail = detail.substring(0, 1100);
        String structure = tree.length() == 0 ? "无可读取控件结构" : tree.toString();
        if (structure.length() > 1900) structure = structure.substring(0, 1900);

        String status = "MT5识别：" + page + "\n可见内容：" + detail +
                "\n\n控件结构（只读诊断）：\n" + structure;
        getSharedPreferences("mt5_observer", MODE_PRIVATE).edit()
                .putString("latest_status", status)
                .putString("latest_visible_text", raw)
                .putString("latest_node_tree", tree.toString())
                .putString("latest_page", page)
                .putLong("updated_at", System.currentTimeMillis()).apply();

        Intent update = new Intent(ACTION_MT5_SCREEN);
        update.setPackage(getPackageName());
        update.putExtra(EXTRA_STATUS, status);
        sendBroadcast(update);
    }

    private String classifyPage(AccessibilityEvent event, String text) {
        String s = text.toLowerCase(Locale.ROOT);
        if (s.contains("modify position") || s.contains("修改持仓") || s.contains("修改订单"))
            return "修改持仓页面";
        if (s.contains("trade") || s.contains("交易") || s.contains("positions") || s.contains("持仓"))
            return "交易/持仓页面（订单字段待核验）";
        if (s.contains("buy") || s.contains("sell") || s.contains("买入") || s.contains("卖出"))
            return "下单页面（未提交）";
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            return "窗口切换";
        return "MT5页面";
    }

    private void collect(AccessibilityNodeInfo node, StringBuilder text,
                         StringBuilder tree, int depth) {
        if (node == null || depth > 18 || tree.length() > 1900) return;
        CharSequence label = node.getText();
        CharSequence desc = node.getContentDescription();
        appendText(text, label);
        if (desc != null && (label == null || !desc.toString().contentEquals(label)))
            appendText(text, desc);

        String value = label != null ? label.toString().trim() : "";
        String description = desc != null ? desc.toString().trim() : "";
        String id = node.getViewIdResourceName();
        CharSequence cls = node.getClassName();
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        boolean clickable = node.isClickable();
        boolean scrollable = node.isScrollable();

        if (!value.isEmpty() || !description.isEmpty() || clickable || scrollable || id != null) {
            indent(tree, depth);
            if (cls != null) tree.append(shorten(cls.toString(), 55));
            if (id != null) tree.append(" id=").append(shorten(id, 90));
            if (!value.isEmpty()) tree.append(" text=").append(shorten(value, 80));
            if (!description.isEmpty()) tree.append(" desc=").append(shorten(description, 70));
            if (clickable) tree.append(" [clickable]");
            if (scrollable) tree.append(" [scrollable]");
            tree.append(" bounds=").append(bounds.flattenToString()).append('\n');
        }

        for (int i = 0; i < node.getChildCount() && tree.length() <= 1900; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collect(child, text, tree, depth + 1);
                child.recycle();
            }
        }
    }

    private void appendText(StringBuilder out, CharSequence value) {
        if (value == null || out.length() > 1100) return;
        String v = value.toString().trim();
        if (v.isEmpty() || v.length() > 160 || out.indexOf(v) >= 0) return;
        if (out.length() > 0) out.append(" | ");
        out.append(v);
    }
    private void indent(StringBuilder out, int depth) {
        for (int i = 0; i < depth && i < 18; i++) out.append("  ");
    }
    private String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
    @Override public void onInterrupt() { }
}
