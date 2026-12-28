package com.example.mt5quicktrade;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

public class OverlayService extends Service {
    private WindowManager wm; private View panel; private EditText lot, sl, tp, entryPrice, currentStop; private TextView status; private Spinner positionSide;
    private android.content.BroadcastReceiver screenReceiver;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate(); wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(14,12,14,12); box.setBackgroundColor(Color.rgb(28,35,45));
        TextView head=new TextView(this); head.setText("MT5 快捷交易 · XAUUSD"); head.setTextColor(Color.WHITE); head.setTextSize(16); head.setPadding(4,4,4,12); box.addView(head);
        lot=field("手数", "0.01"); sl=field("止损 SL（价格，可留空）",""); tp=field("止盈 TP（价格，可留空）","");
        box.addView(lot); box.addView(sl); box.addView(tp);
        TextView beTitle=new TextView(this); beTitle.setText("保本计算输入（从 MT5 持仓页核对后填写）"); beTitle.setTextColor(Color.WHITE); beTitle.setTextSize(12); box.addView(beTitle);
        positionSide=new Spinner(this);
        positionSide.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"BUY 多单","SELL 空单"})); box.addView(positionSide);
        entryPrice=field("持仓开仓价（必填）","");
        currentStop=field("当前止损 SL（无止损填 0）","0");
        box.addView(entryPrice); box.addView(currentStop);
        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        addButton(row,"BUY",0xff16834a,()->confirmTrade("BUY"));
        addButton(row,"SELL",0xffb83232,()->confirmTrade("SELL")); box.addView(row);
        Button be=new Button(this); be.setText("一键保本（全部当前品种持仓）"); be.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff1769aa)); be.setTextColor(Color.WHITE); be.setOnClickListener(v->confirmBreakEven()); box.addView(be);
        LinearLayout closes=new LinearLayout(this);
        addButton(closes,"平多单",0xff555f6d,()->confirmClose("BUY"));
        addButton(closes,"平空单",0xff555f6d,()->confirmClose("SELL")); box.addView(closes);
        Button open=new Button(this); open.setText("打开 MT5"); open.setOnClickListener(v->launchMt5()); box.addView(open);
        status=new TextView(this); status.setText("状态：待命｜等待 MT5 页面识别"); status.setTextColor(0xffcbd5e1); status.setTextSize(11); box.addView(status);
        String previous=getSharedPreferences("mt5_observer",MODE_PRIVATE).getString("latest_status",null);
        if(previous!=null) status.setText(previous);
        screenReceiver=new android.content.BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){
            if(intent!=null && TradeAccessibilityService.ACTION_MT5_SCREEN.equals(intent.getAction())){
                String value=intent.getStringExtra(TradeAccessibilityService.EXTRA_STATUS);
                if(value!=null) status.setText(value);
            }
        }};
        IntentFilter filter=new IntentFilter(TradeAccessibilityService.ACTION_MT5_SCREEN);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver,filter);
        Button close=new Button(this); close.setText("关闭面板"); close.setOnClickListener(v->stopSelf()); box.addView(close);
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.RIGHT;p.x=16;p.y=120;wm.addView(box,p);panel=box;
        head.setOnTouchListener(new View.OnTouchListener(){int sx,sy;float tx,ty;public boolean onTouch(View v,MotionEvent e){if(e.getAction()==0){sx=p.x;sy=p.y;tx=e.getRawX();ty=e.getRawY();return true;}if(e.getAction()==2){p.x=sx+(int)(tx-e.getRawX());p.y=sy+(int)(e.getRawY()-ty);wm.updateViewLayout(panel,p);return true;}return false;}});
    }
    private EditText field(String label,String value){EditText e=new EditText(this);e.setSingleLine(true);e.setText(value);e.setTextColor(Color.WHITE);e.setHintTextColor(0xffaab4c0);e.setHint(label);e.setTextSize(13);return e;}
    private void addButton(LinearLayout row,String label,int color,Runnable action){Button b=new Button(this);b.setText(label);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));row.addView(b,new LinearLayout.LayoutParams(0,WindowManager.LayoutParams.WRAP_CONTENT,1));b.setOnClickListener(v->action.run());}
    private String val(EditText e){return e.getText().toString().trim();}
    private void confirmTrade(String side){
        String volume=val(lot), stop=val(sl), take=val(tp);
        try{double n=Double.parseDouble(volume);if(n<=0||n>100){throw new Exception();}}catch(Exception ex){alert("手数格式错误","请输入大于 0 且不超过 100 的手数。");return;}
        alert("确认模拟订单", "品种：XAUUSD\n方向："+side+"\n手数："+volume+"\nSL："+(stop.isEmpty()?"未设置":stop)+"\nTP："+(take.isEmpty()?"未设置":take)+"\n\n确认后仍需在 MT5 订单页面核对并提交。",()->{status.setText("状态：已请求 "+side+"，等待 MT5 内确认");launchMt5();});
    }
    private void confirmBreakEven(){
        String side=positionSide.getSelectedItemPosition()==0?"BUY":"SELL";
        String entry=val(entryPrice), stop=val(currentStop);
        BreakEvenEngine.Result result=BreakEvenEngine.calculate(side,entry,stop,2);
        if(result.decision==BreakEvenEngine.Decision.INVALID_INPUT){
            alert("无法计算保本价",result.reason); return;
        }
        String target=result.targetStop.stripTrailingZeros().toPlainString();
        String message="方向："+side+"\\n开仓价："+entry+"\\n当前止损："+(stop.isEmpty()?"无":stop)
                +"\\n计算结果："+(result.decision==BreakEvenEngine.Decision.KEEP_BETTER_STOP?"保持现有止损":"建议止损 "+target)
                +"\\n\\n"+result.reason
                +"\\n\\n注意：这是安全计算结果，不是 MT5 已修改成功。请在 MT5 修改持仓并核对服务器确认。";
        alert("保本价计算",message,()->{
            status.setText("保本计算："+(result.decision==BreakEvenEngine.Decision.KEEP_BETTER_STOP?"保持现有止损":"建议 SL "+target)+"｜未发送修改");
            launchMt5();
        });
    }
    private void confirmClose(String side){alert("确认平仓","请求平掉当前 XAUUSD "+(side.equals("BUY")?"多":"空")+"单。\n当前版本不会盲目点击 MT5 平仓按钮。",()->{status.setText("状态：平仓请求已记录；请在 MT5 核对");launchMt5();});}
    private void alert(String title,String message){alert(title,message,null);}
    private void alert(String title,String message,Runnable yes){new AlertDialog.Builder(new android.view.ContextThemeWrapper(this,android.R.style.Theme_Material_Dialog_Alert)).setTitle(title).setMessage(message).setNegativeButton("取消",null).setPositiveButton(yes==null?"知道了":"继续打开 MT5",(d,w)->{if(yes!=null)yes.run();}).show();}
    private void launchMt5(){Intent i=getPackageManager().getLaunchIntentForPackage("net.metaquotes.metatrader5");if(i!=null){i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);}else Toast.makeText(this,"请先安装官方 MT5",Toast.LENGTH_LONG).show();}
    @Override public void onDestroy(){
        if(screenReceiver!=null){try{unregisterReceiver(screenReceiver);}catch(Exception ignored){}}
        if(panel!=null){try{wm.removeView(panel);}catch(Exception ignored){}}
        super.onDestroy();
    }
}