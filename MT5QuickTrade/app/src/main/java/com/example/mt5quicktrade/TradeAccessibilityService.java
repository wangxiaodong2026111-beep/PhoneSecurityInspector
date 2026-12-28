package com.example.mt5quicktrade;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

/**
 * Read-only MT5 screen observer.
 * Deliberately does not click controls, enter orders, close positions or modify stops.
 * This creates a verified observation layer before any transaction automation is considered.
 */
public class TradeAccessibilityService extends AccessibilityService {
    public static final String ACTION_MT5_SCREEN = "com.example.mt5quicktrade.MT5_SCREEN";
    public static final String EXTRA_STATUS = "status";
    private static final String MT5_PACKAGE = "net.metaquotes.metatrader5";
    private long lastPublish;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!MT5_PACKAGE.equals(pkg)) return;

        // Avoid flooding the overlay while MT5 continuously emits content-change events.
        long now = SystemClock.elapsedRealtime();
        if (now - lastPublish < 350) return;
        lastPublish = now;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        StringBuilder visible = new StringBuilder();
        if (root != null) {
            collectVisibleText(root, visible, 0);
            root.recycle();
        }

        String page = classifyPage(event, visible.toString());
        String detail = visible.length() == 0
                ? "MT5 已打开；当前页面没有可读取的文字控件"
                : visible.toString().trim();
        if (detail.length() > 900) detail = detail.substring(0, 900);

        String status = "MT5识别：" + page + "\n" + detail;
        SharedPreferences prefs = getSharedPreferences("mt5_observer", MODE_PRIVATE);
        prefs.edit().putString("latest_status", status)
                .putLong("updated_at", System.currentTimeMillis()).apply();

        Intent update = new Intent(ACTION_MT5_SCREEN);
        update.setPackage(getPackageName());
        update.putExtra(EXTRA_STATUS, status);
        sendBroadcast(update);
    }

    private String classifyPage(AccessibilityEvent event, String text) {
        String s = text.toLowerCase(Locale.ROOT);
        if (s.contains("modify position") || s.contains("修改持仓") || s.contains("修改订单"))
            return "修改持仓页面（只读）";
        if (s.contains("trade") || s.contains("交易") || s.contains("positions") || s.contains("持仓"))
            return "交易/持仓页面（只读，尚未确认具体订单）";
        if (s.contains("buy") || s.contains("sell") || s.contains("买入") || s.contains("卖出"))
            return "下单页面（只读，未提交订单）";
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            return "窗口切换";
        return "MT5页面（只读）";
    }

    private void collectVisibleText(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 18 || out.length() > 900) return;
        CharSequence text = node.getText();
        CharSequence desc = node.getContentDescription();
        appendUnique(out, text);
        if (desc != null && (text == null || !desc.toString().contentEquals(text)))
            appendUnique(out, desc);

        int count = node.getChildCount();
        for (int i = 0; i < count && out.length() <= 900; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collectVisibleText(child, out, depth + 1);
                child.recycle();
            }
        }
    }

    private void appendUnique(StringBuilder out, CharSequence value) {
        if (value == null) return;
        String v = value.toString().trim();
        if (v.isEmpty() || v.length() > 160) return;
        String existing = out.toString();
        if (existing.contains(v)) return;
        if (out.length() > 0) out.append(" | ");
        out.append(v);
    }

    @Override
    public void onInterrupt() { }
}
