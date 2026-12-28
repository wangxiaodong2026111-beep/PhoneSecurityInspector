package com.example.phonesecurityinspector

import android.app.Activity
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var actions: LinearLayout
    private val results = mutableListOf<String>()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(Color.rgb(242, 246, 251))
        }
        val header = TextView(this).apply {
            text = "手机安全卫士\n系统权限检测与管理"
            textSize = 23f
            setTextColor(Color.WHITE)
            setPadding(dp(18), dp(20), dp(18), dp(20))
            setBackgroundColor(Color.rgb(16, 35, 63))
        }
        val scan = Button(this).apply { text = "立即重新检测"; setOnClickListener { scanDevice() } }
        val share = Button(this).apply { text = "分享检测报告"; setOnClickListener { shareReport() } }
        actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        report = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(35, 48, 65))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(header)
        root.addView(scan)
        root.addView(TextView(this).apply {
            text = "权限管理入口（由 Android 系统确认关闭）"
            textSize = 16f
            setPadding(0, dp(12), 0, dp(6))
            setTextColor(Color.rgb(16, 35, 63))
        })
        root.addView(actions)
        root.addView(share)
        root.addView(report)
        root.addView(TextView(this).apply {
            text = "说明：需核实不代表恶意。普通应用无法保证发现系统级或 Root 级监控。关闭权限请在系统设置中确认，勿随意停用系统关键组件。"
            textSize = 11f
            setPadding(0, dp(12), 0, dp(8))
        })
        setContentView(ScrollView(this).apply { addView(root) })
        scanDevice()
    }

    override fun onResume() {
        super.onResume()
        if (::report.isInitialized) scanDevice()
    }

    @Suppress("DEPRECATION")
    private fun apps(): List<PackageInfo> = packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)

    private fun label(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun add(level: String, title: String, detail: String) {
        results.add("[$level] $title\n$detail")
    }

    private fun scanDevice() {
        try {
            scanDeviceInternal()
        } catch (e: Exception) {
            val message = e.javaClass.simpleName + ": " + (e.message ?: "无详细错误")
            report.text = "检测过程遇到系统兼容性异常，应用已保护性停止本轮检测。\n\n错误信息：$message\n\n请将此页面截图发给开发者。"
            actions.removeAllViews()
        }
    }

    private fun scanDeviceInternal() {
        results.clear()
        val access = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val a11y = access.split(':').filter { it.isNotBlank() }
        if (a11y.isEmpty()) add("正常", "无障碍服务", "未检测到已启用的无障碍服务。")
        a11y.forEach { add("需核实", "已启用无障碍服务", it.substringBefore('/') + "：可能读取屏幕或执行操作。") }

        val listeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').filter { it.isNotBlank() }
        if (listeners.isEmpty()) add("正常", "通知读取权限", "未发现启用的通知监听服务。")
        listeners.forEach { add("需核实", "通知读取权限", it.substringBefore('/') + "：可能读取通知内容。") }

        val admins = (getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).activeAdmins.orEmpty()
        if (admins.isEmpty()) add("正常", "设备管理员", "未发现已激活的设备管理员。")
        admins.forEach { add("需核实", "设备管理员", it.packageName) }

        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val installed = apps()
        fun checkOp(op: String, title: String, level: String) {
            val matches = installed.filter { p ->
                try {
                    ops.checkOpNoThrow(op, p.applicationInfo?.uid ?: -1, p.packageName) == AppOpsManager.MODE_ALLOWED
                } catch (_: Exception) { false }
            }
            if (matches.isEmpty()) add("正常", title, "未发现已授权应用，或系统未提供完整信息。")
            matches.take(60).forEach { add(level, title, "${label(it.packageName)} (${it.packageName})") }
        }
        checkOp(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, "悬浮窗权限", "提示")
        checkOp(AppOpsManager.OPSTR_GET_USAGE_STATS, "使用情况访问", "需核实")
        checkOp("android:request_install_packages", "安装未知来源应用", "需核实")
        if (Build.VERSION.SDK_INT >= 30) checkOp("android:manage_external_storage", "管理所有文件", "提示")

        val sensitive = mapOf(
            "android.permission.CAMERA" to "摄像头",
            "android.permission.RECORD_AUDIO" to "麦克风",
            "android.permission.ACCESS_FINE_LOCATION" to "精确位置",
            "android.permission.READ_CONTACTS" to "联系人",
            "android.permission.READ_SMS" to "短信",
            "android.permission.READ_CALL_LOG" to "通话记录"
        )
        var grantedCount = 0
        installed.forEach { p ->
            val perms = p.requestedPermissions ?: return@forEach
            val flags = p.requestedPermissionsFlags ?: IntArray(perms.size)
            perms.forEachIndexed { i, permission ->
                val name = sensitive[permission] ?: return@forEachIndexed
                if (i < flags.size && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                    grantedCount++
                    add("提示", "已授权：$name", "${label(p.packageName)} (${p.packageName})")
                }
            }
        }
        if (grantedCount == 0) add("正常", "敏感权限", "未识别到已授予的常见敏感运行时权限。")

        val vpn = (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork?.let {
            getSystemService(Context.CONNECTIVITY_SERVICE).let { cm ->
                (cm as ConnectivityManager).getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        } == true
        add(if (vpn) "提示" else "正常", "VPN 状态", if (vpn) "当前网络通过 VPN 连接。" else "当前活动网络未显示为 VPN。")

        val remote = installed.filter {
            val s = (it.packageName + " " + label(it.packageName)).lowercase(Locale.ROOT)
            listOf("anydesk", "teamviewer", "rustdesk", "airdroid", "vysor", "splashtop", "远程控制").any(s::contains)
        }
        if (remote.isEmpty()) add("正常", "远程工具名称匹配", "未匹配到内置常见远控工具名称。")
        remote.forEach { add("需核实", "远程控制相关应用", "${label(it.packageName)} (${it.packageName})；名称匹配不代表恶意。") }

        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        report.text = "检测时间：$stamp\n设备：${Build.MANUFACTURER} ${Build.MODEL}\nAndroid：${Build.VERSION.RELEASE}\n\n" +
            results.joinToString("\n\n") + "\n\n提示：需核实不等于恶意，请结合安装来源和实际用途判断。"
        renderActions(a11y.map { it.substringBefore('/') } + listeners.map { it.substringBefore('/') } + admins.map { it.packageName })
    }

    private fun renderActions(detected: List<String>) {
        actions.removeAllViews()
        val entries = listOf(
            "无障碍服务" to Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            "通知读取权限" to Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
            "设备管理员" to Intent("android.settings.DEVICE_ADMIN_SETTINGS"),
            "悬浮窗权限" to Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            "使用情况访问" to Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            "安装未知来源应用" to Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
            "VPN 设置" to Intent(Settings.ACTION_VPN_SETTINGS),
            "应用权限管理" to Intent(Settings.ACTION_APPLICATION_SETTINGS)
        )
        entries.forEach { (name, intent) ->
            actions.addView(Button(this).apply {
                text = "打开${name}设置"
                setOnClickListener { openSettings(intent) }
            })
        }
        detected.distinct().take(30).forEach { pkg ->
            actions.addView(Button(this).apply {
                text = "管理应用：${label(pkg)}"
                setOnClickListener {
                    openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                }
            })
        }
    }

    private fun openSettings(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun shareReport() {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "手机安全卫士检测报告")
            putExtra(Intent.EXTRA_TEXT, report.text.toString())
        }, "分享检测报告"))
    }
}