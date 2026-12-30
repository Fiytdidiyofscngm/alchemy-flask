package com.flask.timer;
import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.*;
import android.provider.Settings;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import java.util.HashSet;

public class FollowService extends Service {
  final Handler h = new Handler(Looper.getMainLooper());
  SharedPreferences s; TextView strip; String front = ""; long last, query, dms, run; boolean was;
  public IBinder onBind(Intent i) { return null; }
  /* fish health: only 9 AM to 1 AM. Not studying: 100 to 0 in 60 min. Studying: 0 to 100 in 40 min. */
  static void fish(SharedPreferences s, boolean st) {
    long now = System.currentTimeMillis(), last = s.getLong("fts", now);
    float h = s.getFloat("fh", 100f); int fd = s.getInt("fd", 0);
    if (now - last > 3 * 86400000L) last = now - 3 * 86400000L;
    java.util.Calendar c = java.util.Calendar.getInstance();
    c.setTimeInMillis(last); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0); c.set(java.util.Calendar.HOUR_OF_DAY, 9); c.add(java.util.Calendar.DAY_OF_MONTH, -1);
    while (true) {
      long ws = c.getTimeInMillis(), we = ws + 16 * 3600000L;
      if (ws > now) break;
      long a = Math.max(last, ws), b = Math.min(now, we);
      if (b > a && h > 0) {
        float sec = (b - a) / 1000f;
        if (st) h = Math.min(100f, h + sec * 100f / 2400f);
        else { h = Math.max(0f, h - sec * 100f / 3600f); if (h <= 0) fd++; }
      }
      c.add(java.util.Calendar.DAY_OF_MONTH, 1);
    }
    int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    if (hr >= 1 && hr < 9) h = 100f;
    s.edit().putFloat("fh", h).putInt("fd", fd).putLong("fts", now).apply();
  }
  public void onCreate() {
    s = getSharedPreferences("t", 0);
    NotificationManager n = getSystemService(NotificationManager.class);
    n.createNotificationChannel(new NotificationChannel("f", "Study timer", NotificationManager.IMPORTANCE_LOW));
    n.createNotificationChannel(new NotificationChannel("a", "Study alerts", NotificationManager.IMPORTANCE_HIGH));
    startForeground(1, build("f", "Alchemy Flask is watching your study time", null));
    if (Settings.canDrawOverlays(this)) {
      strip = new TextView(this);
      strip.setTextColor(Color.WHITE); strip.setBackgroundColor(0xFF0F1419); strip.setPadding(30, 4, 30, 4);
      WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
      p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; p.alpha = 0.8f;
      strip.setVisibility(View.GONE);
      getSystemService(WindowManager.class).addView(strip, p);
    }
    last = SystemClock.elapsedRealtime(); query = System.currentTimeMillis() - 10000;
    h.post(tick);
  }
  Notification build(String ch, String title, String text) {
    Notification.Builder b = new Notification.Builder(this, ch).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setAutoCancel(true)
      .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    if (text != null) b.setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text));
    return b.build();
  }
  void alert(int id, String title, String text) { getSystemService(NotificationManager.class).notify(id, build("a", title, text)); }
  String label(String pkg) {
    try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
    catch (Exception e) { return "this app"; }
  }
  final Runnable tick = new Runnable() { public void run() {
    String sd = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date(System.currentTimeMillis() - 3 * 3600000L)), prev = s.getString("sd", "");
    if (!sd.equals(prev)) {
      SharedPreferences.Editor ed = s.edit().putString("sd", sd);
      if (!prev.isEmpty()) { ed.putBoolean("armed", false).putLong("ms", 0).putInt("hrs", 0).putLong("run", 0); run = 0; was = false; }
      ed.apply();
    }
    boolean armed = s.getBoolean("armed", false), watch = s.getBoolean("watch", false);
    if (!armed && !watch) { stopSelf(); return; }
    long now = System.currentTimeMillis();
    UsageEvents ev = getSystemService(UsageStatsManager.class).queryEvents(query, now);
    UsageEvents.Event e = new UsageEvents.Event();
    while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) front = e.getPackageName(); }
    query = now - 2000;
    boolean awake = getSystemService(PowerManager.class).isInteractive() && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    boolean on = armed && awake && front.equals(s.getString("pkg", ""));
    long mono = SystemClock.elapsedRealtime(), total = s.getInt("total", 1500) * 1000L, ms = s.getLong("ms", 0);
    String day = sd;
    long d = mono - last;
    if (on && was) {
      ms = Math.min(total, ms + d); run += d;
      s.edit().putLong("d_" + day, s.getLong("d_" + day, 0) + d).apply();
      if (run >= 3600000L) s.edit().putBoolean("h_" + day, true).apply();
    } else if (!on) {
      if (was && armed) s.edit().putInt("p_" + day, s.getInt("p_" + day, 0) + 1).apply();
      run = 0;
    }
    s.edit().putLong("run", run).apply();
    if (watch && awake && s.getStringSet("dpk", new HashSet<String>()).contains(front)) dms += mono - last; else dms = 0;
    last = mono; was = on;
    fish(s, on);

    if (armed) {
      s.edit().putLong("ms", ms).apply();
      long left = (total - ms + 999) / 1000;
      if (strip != null) strip.setText(String.format("%d:%02d:%02d", left / 3600, left / 60 % 60, left % 60));
      int hrs = (int) (ms / 3600000L);
      if (hrs > s.getInt("hrs", 0)) {
        s.edit().putInt("hrs", hrs).apply();
        if (ms < total) {
          long r = total - ms;
          alert(10 + hrs, "Well done!", "You completed " + hrs + (hrs == 1 ? " hour" : " hours") + ". Keep going, you still have "
            + String.format("%dh %02dm", r / 3600000L, r / 60000L % 60) + " left to finish.");
        }
      }
      if (ms >= total) {
        s.edit().putBoolean("armed", false).apply();
        alert(2, "Elixir complete. Well done!", "You finished your whole study time.");
      }
    }
    if (strip != null) strip.setVisibility(on ? View.VISIBLE : View.GONE);

    int lim = s.getInt("wmin", 15);
    if (dms >= lim * 60000L) {
      dms = 0;
      alert(3, "Time to study!", "You have been on " + label(front) + " for " + lim + " minutes. Stop now and start studying.");
    }
    h.postDelayed(this, 500);
  } };
  public void onDestroy() {
    h.removeCallbacks(tick);
    if (strip != null) getSystemService(WindowManager.class).removeView(strip);
  }
}
