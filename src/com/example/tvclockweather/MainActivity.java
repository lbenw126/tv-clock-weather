package com.example.tvclockweather;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String PREF_NAME = "tvclock";

    private static final String[] CITY_NAMES = {
            "北京", "上海", "广州", "深圳", "杭州", "成都", "武汉", "西安",
            "南京", "重庆", "天津", "苏州", "郑州", "长沙", "青岛", "沈阳"
    };
    private static final double[] CITY_LAT = {
            39.9042, 31.2304, 23.1291, 22.5431, 30.2741, 30.5728, 30.5928, 34.3416,
            32.0603, 29.5630, 39.3434, 31.2989, 34.7466, 28.2282, 36.0671, 41.8057
    };
    private static final double[] CITY_LON = {
            116.4074, 121.4737, 113.2644, 114.0579, 120.1551, 104.0668, 114.3055, 108.9398,
            118.7969, 106.5516, 117.3616, 120.5853, 113.6254, 112.9388, 120.3826, 123.4315
    };

    private LinearLayout root;
    private AutoFitTextView timeText;
    private AutoFitTextView dateText;
    private AutoFitTextView weatherNowText;
    private AutoFitTextView[] forecastDateRows = new AutoFitTextView[5];
    private AutoFitTextView[] forecastWeatherRows = new AutoFitTextView[5];
    private AutoFitTextView forecastTitle;
    private ImageView settingsIcon;

    private final Handler handler = new Handler();
    private SharedPreferences prefs;

    private int cityIndex = 0;
    private boolean burnProtection = true;
    private int nightStart = 22;
    private int nightEnd = 6;
    private int nightBrightness = 20;
    private int dayBrightness = 100;
    private int burnOffset = 0;

    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable weatherRunnable = new Runnable() {
        @Override
        public void run() {
            fetchWeather();
            handler.postDelayed(this, 60 * 60 * 1000);
        }
    };

    private final Runnable burnRunnable = new Runnable() {
        @Override
        public void run() {
            applyBurnOffset();
            handler.postDelayed(this, 60 * 1000);
        }
    };

    private final Runnable brightnessRunnable = new Runnable() {
        @Override
        public void run() {
            applyBrightness();
            handler.postDelayed(this, 60 * 1000);
        }
    };

    // 左上角设置图标 30 秒后自动隐藏
    private final Runnable hideIconRunnable = new Runnable() {
        @Override
        public void run() {
            if (settingsIcon != null) {
                settingsIcon.setVisibility(View.INVISIBLE);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        loadSettings();
        buildUi();
        updateClock();
        applyBrightness();
        handler.post(clockRunnable);
        handler.post(weatherRunnable);
        if (burnProtection) {
            handler.post(burnRunnable);
        }
        handler.post(brightnessRunnable);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadSettings();
        applyBrightness();
        handler.removeCallbacks(burnRunnable);
        if (burnProtection) {
            handler.post(burnRunnable);
        } else {
            root.setTranslationX(0);
            root.setTranslationY(0);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** 检测屏幕点击：显示设置图标并重新开始 30 秒隐藏倒计时。 */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            showSettingsIcon();
        }
        return super.onTouchEvent(event);
    }

    /** 显示设置图标，并在 30 秒后自动隐藏。 */
    private void showSettingsIcon() {
        if (settingsIcon == null) {
            return;
        }
        settingsIcon.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideIconRunnable);
        handler.postDelayed(hideIconRunnable, 30 * 1000);
    }

    private void buildUi() {
        // 主屏配色：深蓝到近黑的渐变背景，替代纯黑，观感更有层次
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#0B1B2B"), Color.parseColor("#050A12"), Color.parseColor("#101C2E")});
        root.setBackground(bg);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(24, 16, 24, 16);

        // 各区块按权重分配高度，字体由 AutoFitTextView 按实际宽高自适应，避免不同分辨率下重叠
        timeText = makeText("", 110, Color.parseColor("#F5FAFF"), 3.2f);
        dateText = makeText("", 40, Color.parseColor("#8FC7E8"), 1.3f);
        weatherNowText = makeText("天气加载中...", 44, Color.parseColor("#FFD98A"), 2.0f);
        forecastTitle = makeText("天气加载中...", 24, Color.parseColor("#7FD4C1"), 0.7f);

        // 5 日预报：水平 5 列，每列上下两行——上排日期，下排天气+温度，位置一一对应
        LinearLayout forecastRow = new LinearLayout(this);
        forecastRow.setOrientation(LinearLayout.HORIZONTAL);
        forecastRow.setGravity(Gravity.CENTER_VERTICAL);
        forecastRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 2.2f));
        for (int i = 0; i < 5; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f);
            cellLp.setMargins(6, 0, 6, 0);
            cell.setLayoutParams(cellLp);

            forecastDateRows[i] = new AutoFitTextView(this, 20, 1, Color.parseColor("#7FD4C1"));
            forecastDateRows[i].setGravity(Gravity.CENTER);
            forecastDateRows[i].setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));

            forecastWeatherRows[i] = new AutoFitTextView(this, 22, 1, Color.parseColor("#E8F1FA"));
            forecastWeatherRows[i].setGravity(Gravity.CENTER);
            forecastWeatherRows[i].setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));

            cell.addView(forecastDateRows[i]);
            cell.addView(forecastWeatherRows[i]);
            forecastRow.addView(cell);
        }

        root.addView(timeText);
        root.addView(dateText);
        root.addView(weatherNowText);
        root.addView(forecastTitle);
        root.addView(forecastRow);

        // 用 FrameLayout 叠加左上角设置齿轮图标
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.addView(root);

        settingsIcon = new ImageView(this);
        settingsIcon.setImageDrawable(makeGearDrawable());
        settingsIcon.setContentDescription("设置");
        settingsIcon.setFocusable(true);
        settingsIcon.setClickable(true);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(96, 96);
        iconLp.gravity = Gravity.TOP | Gravity.START;
        iconLp.setMargins(24, 24, 0, 0);
        settingsIcon.setLayoutParams(iconLp);
        settingsIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });
        frame.addView(settingsIcon);

        setContentView(frame);

        // 布局完成后统一重算一次字号，确保所有视图拿到最终宽高后再自适应
        root.post(new Runnable() {
            @Override
            public void run() {
                refitAll(root);
            }
        });
        // 启动图标 30 秒隐藏倒计时
        showSettingsIcon();
    }

    /** 用代码绘制齿轮图标，不依赖字体或图片资源。 */
    private BitmapDrawable makeGearDrawable() {
        int s = 96;
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#8FAFC0"));
        float cx = s / 2f;
        float cy = s / 2f;
        // 8 个齿
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4;
            float x1 = cx + (float) (Math.cos(ang) * 26);
            float y1 = cy + (float) (Math.sin(ang) * 26);
            float x2 = cx + (float) (Math.cos(ang) * 38);
            float y2 = cy + (float) (Math.sin(ang) * 38);
            p.setStrokeWidth(14);
            p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(x1, y1, x2, y2, p);
        }
        // 环形主体
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, 28, p);
        // 中心镂空
        p.setColor(Color.parseColor("#0B1B2B"));
        c.drawCircle(cx, cy, 11, p);
        return new BitmapDrawable(getResources(), bmp);
    }

    /** 递归遍历视图树，触发所有自适应文本重新计算字号。 */
    private void refitAll(View v) {
        if (v instanceof AutoFitTextView) {
            ((AutoFitTextView) v).fit();
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                refitAll(group.getChildAt(i));
            }
        }
    }

    private AutoFitTextView makeText(String text, float sizeSp, int color, float weight) {
        AutoFitTextView tv = new AutoFitTextView(this, sizeSp, 1, color);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, weight));
        return tv;
    }

    private void loadSettings() {
        cityIndex = prefs.getInt("city_index", 0);
        if (cityIndex < 0 || cityIndex >= CITY_NAMES.length) {
            cityIndex = 0;
        }
        burnProtection = prefs.getBoolean("burn_protection", true);
        nightStart = prefs.getInt("night_start", 22);
        nightEnd = prefs.getInt("night_end", 6);
        nightBrightness = prefs.getInt("night_brightness", 20);
        dayBrightness = prefs.getInt("day_brightness", 100);
    }

    private void updateClock() {
        Date now = new Date();
        timeText.setText(new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now));
        dateText.setText(new SimpleDateFormat("yyyy年MM月dd日  EEEE", Locale.CHINA).format(now));
    }

    private void fetchWeather() {
        final double lat = CITY_LAT[cityIndex];
        final double lon = CITY_LON[cityIndex];
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    String urlStr = "https://api.open-meteo.com/v1/forecast"
                            + "?latitude=" + lat
                            + "&longitude=" + lon
                            + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                            + "&timezone=Asia%2FShanghai&forecast_days=5";
                    conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(12000);
                    conn.setRequestMethod("GET");
                    if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                        throw new IllegalStateException("HTTP " + conn.getResponseCode());
                    }
                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();
                    final JSONObject json = new JSONObject(sb.toString());
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            updateWeatherUi(json);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            forecastTitle.setText("天气获取失败：" + e.getMessage() + "（将自动重试）");
                        }
                    });
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
            }
        }).start();
    }

    private void updateWeatherUi(JSONObject json) {
        try {
            JSONObject cur = json.getJSONObject("current");
            double temp = cur.getDouble("temperature_2m");
            double feels = cur.getDouble("apparent_temperature");
            int humidity = cur.getInt("relative_humidity_2m");
            double wind = cur.getDouble("wind_speed_10m");
            int code = cur.getInt("weather_code");
            weatherNowText.setText(Math.round(temp) + "°C  " + weatherCodeToText(code)
                    + "  体感 " + Math.round(feels) + "°C  湿度 " + humidity + "%  风速 "
                    + Math.round(wind) + " km/h");

            JSONObject daily = json.getJSONObject("daily");
            JSONArray times = daily.getJSONArray("time");
            JSONArray codes = daily.getJSONArray("weather_code");
            JSONArray highs = daily.getJSONArray("temperature_2m_max");
            JSONArray lows = daily.getJSONArray("temperature_2m_min");
            int count = Math.min(5, times.length());
            for (int i = 0; i < 5; i++) {
                if (i < count) {
                    String d = times.getString(i);
                    String md = d.length() >= 10 ? d.substring(5).replace("-", "/") : d;
                    int dayCode = codes.getInt(i);
                    int type = weatherCodeToType(dayCode);
                    // 日期行：有效天气才在日期前加小图标；未知/缺失时只显示日期，避免出错
                    BitmapDrawable icon = makeWeatherIcon(type);
                    if (icon != null) {
                        icon.setBounds(0, 0, icon.getIntrinsicWidth(), icon.getIntrinsicHeight());
                        SpannableString dateWithIcon = new SpannableString("\uFFFC " + md);
                        dateWithIcon.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_BASELINE),
                                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        forecastDateRows[i].setText(dateWithIcon);
                    } else {
                        forecastDateRows[i].setText(md);
                    }
                    // 天气行：文字颜色随当天天气类别变化
                    forecastWeatherRows[i].setTextColor(weatherTypeToColor(type));
                    forecastWeatherRows[i].setText(weatherCodeToText(dayCode) + " "
                            + Math.round(highs.getDouble(i)) + "°/" + Math.round(lows.getDouble(i)) + "°");
                } else {
                    forecastDateRows[i].setText("");
                    forecastWeatherRows[i].setText("");
                }
            }
            forecastTitle.setText(CITY_NAMES[cityIndex] + "  未来 5 日天气  更新于 "
                    + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        } catch (Exception e) {
            forecastTitle.setText("天气数据解析失败：" + e.getMessage());
        }
    }

    // 天气类别（用于图标与配色）
    private static final int WT_UNKNOWN = -1;
    private static final int WT_SUNNY = 0;
    private static final int WT_PARTLY = 1;
    private static final int WT_OVERCAST = 2;
    private static final int WT_FOG = 3;
    private static final int WT_RAIN = 4;
    private static final int WT_SNOW = 5;
    private static final int WT_THUNDER = 6;

    private String weatherCodeToText(int code) {
        switch (code) {
            case 0: return "晴";
            case 1: return "大部晴朗";
            case 2: return "局部多云";
            case 3: return "阴";
            case 45: case 48: return "雾";
            case 51: case 53: case 55: return "毛毛雨";
            case 56: case 57: return "冻毛毛雨";
            case 61: case 63: case 65: return "降雨";
            case 66: case 67: return "冻雨";
            case 71: case 73: case 75: return "降雪";
            case 77: return "米雪";
            case 80: case 81: case 82: return "阵雨";
            case 85: case 86: return "阵雪";
            case 95: return "雷阵雨";
            case 96: case 99: return "雷暴伴冰雹";
            default: return "未知";
        }
    }

    /** 将 WMO 天气代码归为图标/配色类别；未知代码返回 WT_UNKNOWN（不显示图标）。 */
    private int weatherCodeToType(int code) {
        if (code == 0 || code == 1) return WT_SUNNY;
        if (code == 2) return WT_PARTLY;
        if (code == 3) return WT_OVERCAST;
        if (code == 45 || code == 48) return WT_FOG;
        if (code == 51 || code == 53 || code == 55 || code == 56 || code == 57
                || code == 61 || code == 63 || code == 65 || code == 66 || code == 67
                || code == 80 || code == 81 || code == 82) return WT_RAIN;
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) return WT_SNOW;
        if (code == 95 || code == 96 || code == 99) return WT_THUNDER;
        return WT_UNKNOWN;
    }

    /** 天气类别对应的主题色，用于 5 日预报天气文字。 */
    private int weatherTypeToColor(int type) {
        switch (type) {
            case WT_SUNNY:    return Color.parseColor("#FFD98A");
            case WT_PARTLY:   return Color.parseColor("#B8D4E8");
            case WT_OVERCAST: return Color.parseColor("#A8B4C0");
            case WT_FOG:      return Color.parseColor("#C0C8D0");
            case WT_RAIN:     return Color.parseColor("#79B4EC");
            case WT_SNOW:     return Color.parseColor("#BEE6F2");
            case WT_THUNDER:  return Color.parseColor("#C0A8F0");
            default:          return Color.parseColor("#E8F1FA");
        }
    }

    /** 用代码绘制天气小图标；未知类别返回 null（调用方不显示图标，避免出错）。 */
    private BitmapDrawable makeWeatherIcon(int type) {
        if (type == WT_UNKNOWN) {
            return null;
        }
        float dens = getResources().getDisplayMetrics().density;
        int s = Math.max(18, Math.round(22 * dens));
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float u = s / 24f;

        switch (type) {
            case WT_SUNNY:
                drawSun(c, s / 2f, s / 2f, 4.6f * u, Color.parseColor("#FFC94A"));
                break;
            case WT_PARTLY:
                drawSun(c, s * 0.30f, s * 0.32f, 3.1f * u, Color.parseColor("#FFC94A"));
                drawCloud(c, s * 0.58f, s * 0.60f, u * 0.86f, Color.parseColor("#D8E4EE"));
                break;
            case WT_OVERCAST:
                drawCloud(c, s / 2f, s / 2f, u, Color.parseColor("#98A6B4"));
                break;
            case WT_FOG:
                drawCloud(c, s / 2f, s * 0.42f, u * 0.90f, Color.parseColor("#B6C2CE"));
                drawHaze(c, s, u);
                break;
            case WT_RAIN:
                drawCloud(c, s / 2f, s * 0.40f, u * 0.94f, Color.parseColor("#7E93A8"));
                drawDrops(c, s, u, Color.parseColor("#5FA8F0"), false);
                break;
            case WT_SNOW:
                drawCloud(c, s / 2f, s * 0.40f, u * 0.94f, Color.parseColor("#9AAEC0"));
                drawDrops(c, s, u, Color.parseColor("#D6F0FA"), true);
                break;
            case WT_THUNDER:
                drawCloud(c, s / 2f, s * 0.36f, u * 0.92f, Color.parseColor("#6C7A90"));
                drawBolt(c, s);
                break;
            default:
                return null;
        }
        return new BitmapDrawable(getResources(), bmp);
    }

    private void drawSun(Canvas c, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeWidth(Math.max(1.6f, r * 0.22f));
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            c.drawLine((float) (cx + Math.cos(a) * r * 1.35), (float) (cy + Math.sin(a) * r * 1.35),
                    (float) (cx + Math.cos(a) * r * 1.85), (float) (cy + Math.sin(a) * r * 1.85), p);
        }
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r, p);
    }

    private void drawCloud(Canvas c, float cx, float cy, float sc, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new android.graphics.RectF(cx - 13 * sc, cy - 1 * sc, cx + 13 * sc, cy + 7 * sc),
                3 * sc, 3 * sc, p);
        c.drawCircle(cx - 7 * sc, cy + 1 * sc, 6 * sc, p);
        c.drawCircle(cx + 1 * sc, cy - 4 * sc, 8 * sc, p);
        c.drawCircle(cx + 9 * sc, cy + 1 * sc, 6 * sc, p);
    }

    private void drawHaze(Canvas c, float s, float u) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#CBD5DF"));
        p.setStrokeWidth(2 * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        float fy = s * 0.76f;
        c.drawLine(s * 0.16f, fy, s * 0.84f, fy, p);
        c.drawLine(s * 0.28f, fy + 4 * u, s * 0.72f, fy + 4 * u, p);
    }

    private void drawDrops(Canvas c, float s, float u, int color, boolean snow) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < 3; k++) {
            float rx = s * (0.30f + 0.20f * k);
            if (snow) {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(rx, s * 0.74f, 1.7f * u, p);
                c.drawCircle(rx, s * 0.86f, 1.2f * u, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f * u);
                c.drawLine(rx, s * 0.66f, rx - 2 * u, s * 0.86f, p);
            }
        }
    }

    private void drawBolt(Canvas c, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#FFD24A"));
        p.setStyle(Paint.Style.FILL);
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(s * 0.55f, s * 0.58f);
        path.lineTo(s * 0.42f, s * 0.78f);
        path.lineTo(s * 0.52f, s * 0.78f);
        path.lineTo(s * 0.45f, s * 0.95f);
        path.lineTo(s * 0.67f, s * 0.71f);
        path.lineTo(s * 0.56f, s * 0.71f);
        path.lineTo(s * 0.63f, s * 0.58f);
        path.close();
        c.drawPath(path, p);
    }

    private void applyBurnOffset() {
        if (!burnProtection) {
            return;
        }
        int[] offsets = {0, 3, 6, 9, 6, 3};
        int off = offsets[burnOffset % offsets.length];
        root.setTranslationX(off);
        root.setTranslationY(off / 2);
        burnOffset++;
    }

    private void applyBrightness() {
        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY);
        boolean isNight;
        if (nightStart > nightEnd) {
            isNight = hour >= nightStart || hour < nightEnd;
        } else {
            isNight = hour >= nightStart && hour < nightEnd;
        }
        int value = isNight ? nightBrightness : dayBrightness;
        if (value < 1) value = 1;
        if (value > 100) value = 100;

        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = value / 100f;
        getWindow().setAttributes(lp);

        if (Settings.System.canWrite(this)) {
            try {
                Settings.System.putInt(getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, value * 255 / 100);
            } catch (Exception ignored) {
            }
        }
    }

    private void showSettings() {
        final String[] items = {"选择城市", "防烧屏开关", "亮度时段设置", "授予系统亮度权限", "关于"};
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = 8;
        list.setPadding(pad, pad, pad, pad);

        for (int i = 0; i < items.length; i++) {
            final int which = i;
            TextView item = new TextView(this);
            item.setText(items[i]);
            item.setTextSize(22f);
            item.setTextColor(Color.parseColor("#E8F1FA"));
            item.setPadding(28, 26, 28, 26);
            item.setFocusable(true);
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    switch (which) {
                        case 0: showCityDialog(); break;
                        case 1: showBurnDialog(); break;
                        case 2: showBrightnessDialog(); break;
                        case 3: requestWriteSettings(); break;
                        case 4: showAbout(); break;
                        default: break;
                    }
                }
            });
            list.addView(item);
        }
        scroll.addView(list);

        new AlertDialog.Builder(this)
                .setTitle("设置")
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showCityDialog() {
        new AlertDialog.Builder(this)
                .setTitle("选择城市")
                .setItems(CITY_NAMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        cityIndex = which;
                        prefs.edit().putInt("city_index", which).apply();
                        fetchWeather();
                    }
                })
                .show();
    }

    private void showBurnDialog() {
        String[] opts = {"开启（推荐，定时轻微位移防烧屏）", "关闭"};
        new AlertDialog.Builder(this)
                .setTitle("防烧屏")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        burnProtection = (which == 0);
                        prefs.edit().putBoolean("burn_protection", burnProtection).apply();
                        handler.removeCallbacks(burnRunnable);
                        if (burnProtection) {
                            handler.post(burnRunnable);
                        } else {
                            root.setTranslationX(0);
                            root.setTranslationY(0);
                        }
                    }
                })
                .show();
    }

    private void showBrightnessDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = 24;
        box.setPadding(pad, pad, pad, pad);

        final EditText etNightStart = numberField("夜间开始小时(0-23)", nightStart, box);
        final EditText etNightEnd = numberField("夜间结束小时(0-23)", nightEnd, box);
        final EditText etNightBright = numberField("夜间亮度(1-100)", nightBrightness, box);
        final EditText etDayBright = numberField("白天亮度(1-100)", dayBrightness, box);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("亮度时段设置")
                .setView(scroll)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            int ns = Integer.parseInt(etNightStart.getText().toString());
                            int ne = Integer.parseInt(etNightEnd.getText().toString());
                            int nb = Integer.parseInt(etNightBright.getText().toString());
                            int db = Integer.parseInt(etDayBright.getText().toString());
                            nightStart = clamp(ns, 0, 23);
                            nightEnd = clamp(ne, 0, 23);
                            nightBrightness = clamp(nb, 1, 100);
                            dayBrightness = clamp(db, 1, 100);
                            prefs.edit()
                                    .putInt("night_start", nightStart)
                                    .putInt("night_end", nightEnd)
                                    .putInt("night_brightness", nightBrightness)
                                    .putInt("day_brightness", dayBrightness)
                                    .apply();
                            applyBrightness();
                            Toast.makeText(MainActivity.this, "已保存并应用", Toast.LENGTH_SHORT).show();
                        } catch (NumberFormatException e) {
                            Toast.makeText(MainActivity.this, "请输入有效数字", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private EditText numberField(String label, int value, LinearLayout parent) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(18f);
        tv.setTextColor(Color.parseColor("#CCCCCC"));
        parent.addView(tv);
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(value));
        et.setTextSize(20f);
        et.setTextColor(Color.WHITE);
        parent.addView(et);
        return et;
    }

    private int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private void requestWriteSettings() {
        if (Settings.System.canWrite(this)) {
            Toast.makeText(this, "已拥有系统亮度修改权限", Toast.LENGTH_SHORT).show();
        } else {
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        }
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("关于")
                .setMessage("TV时钟天气 v1.7\n\n大字体时间/日期、实时天气与5日预报、深色渐变底、防烧屏位移、分时段自动亮度。\n\n5日预报按天气显示小图标，天气文字颜色随晴雨变化；天气拉取失败时不显示图标，避免出错。\n\n设置图标位于左上角，30 秒后自动隐藏，点击屏幕任意位置可再次唤出。\n\n天气每小时自动更新。\n天气数据来自 Open-Meteo（无需 API Key）。\n目标设备：Android TV 9.0")
                .setPositiveButton("确定", null)
                .show();
    }
}
