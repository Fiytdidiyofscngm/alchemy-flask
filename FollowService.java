package com.flask.timer;
import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;

public class FollowService extends Service {
  final Handler h = new Handler(Looper.getMainLooper());
  SharedPreferences s; TextView strip; String front = ""; long last, query; boolean was;
  public IBinder onBind(Intent i) { return null; }
  public void onCreate() {
    s = getSharedPreferences("t", 0);
    NotificationManager n = getSystemService(NotificationManager.class);
    n.createNotificationChannel(new NotificationChannel("f", "Study timer", NotificationManager.IMPORTANCE_LOW));
    startForeground(1, note("Following your study app"));
    strip = new TextView(this);
    strip.setTextColor(Color.WHITE); strip.setBackgroundColor(0xFF0F1419); strip.setPadding(30, 4, 30, 4);
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; p.alpha = 0.8f;
    strip.setVisibility(View.GONE);
    getSystemService(WindowManager.class).addView(strip, p);
    last = SystemClock.elapsedRealtime(); query = System.currentTimeMillis() - 10000;
    h.post(tick);
  }
  Notification note(String t) {
    return new Notification.Builder(this, "f").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(t).setOnlyAlertOnce(true)
      .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
  }
  final Runnable tick = new Runnable() { public void run() {
    long now = System.currentTimeMillis();
    UsageEvents ev = getSystemService(UsageStatsManager.class).queryEvents(query, now);
    UsageEvents.Event e = new UsageEvents.Event();
    while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) front = e.getPackageName(); }
    query = now - 2000;
    boolean on = front.equals(s.getString("pkg", "")) && getSystemService(PowerManager.class).isInteractive()
      && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    long mono = SystemClock.elapsedRealtime(), total = s.getInt("total", 1500) * 1000L, ms = s.getLong("ms", 0);
    if (on && was) ms = Math.min(total, ms + mono - last);
    last = mono; was = on;
    s.edit().putLong("ms", ms).apply();
    long left = (total - ms + 999) / 1000;
    strip.setText(String.format("%d:%02d:%02d", left / 3600, left / 60 % 60, left % 60));
    strip.setVisibility(on ? View.VISIBLE : View.GONE);
    if (ms >= total) {
      s.edit().putBoolean("armed", false).apply();
      getSystemService(NotificationManager.class).notify(2, note("Elixir complete. Well done!"));
      stopSelf(); return;
    }
    h.postDelayed(this, 500);
  } };
  public void onDestroy() { h.removeCallbacks(tick); getSystemService(WindowManager.class).removeView(strip); }
}
