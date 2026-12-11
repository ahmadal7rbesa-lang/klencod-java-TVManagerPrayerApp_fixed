package com.klencod.tvmanager;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private TextView tvPrayerTimes, tvStatus;
    private EditText etTvIp, etTextToSend;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvPrayerTimes = findViewById(R.id.tvPrayerTimes);
        tvStatus = findViewById(R.id.tvStatus);
        etTvIp = findViewById(R.id.etTvIp);
        etTextToSend = findViewById(R.id.etTextToSend);
        Button btnSendText = findViewById(R.id.btnSendText);
        Button btnSendEnter = findViewById(R.id.btnSendEnter);

        prefs = getSharedPreferences("TVPrefs", MODE_PRIVATE);
        etTvIp.setText(prefs.getString("tv_ip", ""));

        fetchPrayerTimes();

        btnSendText.setOnClickListener(v -> {
            String ip = etTvIp.getText().toString().trim();
            String text = etTextToSend.getText().toString();
            if (ip.isEmpty() || text.isEmpty()) {
                Toast.makeText(this, "أدخل IP التلفزيون والنص أولاً", Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.edit().putString("tv_ip", ip).apply();
            String escapedText = text.replace(" ", "%s");
            sendAdbShellCommand(ip, "input text \"" + escapedText + "\"");
        });

        btnSendEnter.setOnClickListener(v -> {
            String ip = etTvIp.getText().toString().trim();
            if (ip.isEmpty()) return;
            sendAdbShellCommand(ip, "input keyevent 66");
        });
    }

    private void fetchPrayerTimes() {
        new Thread(() -> {
            try {
                String apiUrl = "https://api.aladhan.com/v1/timingsByCity?city=Buraydah&country=Saudi%20Arabia&method=4";
                URL url = new URL(apiUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
                reader.close();

                JSONObject json = new JSONObject(response.toString());
                JSONObject timings = json.getJSONObject("data").getJSONObject("timings");

                String formatted = "الفجر: " + timings.getString("Fajr") + "   |   " +
                                   "الشروق: " + timings.getString("Sunrise") + "\n" +
                                   "الظهر: " + timings.getString("Dhuhr") + "   |   " +
                                   "العصر: " + timings.getString("Asr") + "\n" +
                                   "المغرب: " + timings.getString("Maghrib") + "   |   " +
                                   "العشاء: " + timings.getString("Isha");

                runOnUiThread(() -> tvPrayerTimes.setText(formatted));

            } catch (Exception e) {
                runOnUiThread(() -> tvPrayerTimes.setText("تعذر جلب المواقيت. تأكد من الاتصال بالإنترنت."));
            }
        }).start();
    }

    private void sendAdbShellCommand(String ip, String shellCommand) {
        runOnUiThread(() -> tvStatus.setText("الحالة: جاري الإرسال إلى " + ip + "..."));
        new Thread(() -> {
            try (Socket socket = new Socket(ip, 5555)) {
                socket.setSoTimeout(4000);
                OutputStream out = socket.getOutputStream();

                byte[] banner = "host::\0".getBytes(StandardCharsets.UTF_8);
                out.write(buildAdbPacket(0x4e584e43, 0x01000000, 4096, banner));
                out.flush();
                Thread.sleep(200);

                byte[] cmdBytes = ("shell:" + shellCommand + "\0").getBytes(StandardCharsets.UTF_8);
                out.write(buildAdbPacket(0x4e45504f, 1, 0, cmdBytes));
                out.flush();
                Thread.sleep(300);

                runOnUiThread(() -> tvStatus.setText("الحالة: تم الإرسال بنجاح ✓"));
            } catch (Exception e) {
                runOnUiThread(() -> tvStatus.setText("خطأ في الاتصال: تأكد من تفعيل تصحيح USB على التلفزيون"));
            }
        }).start();
    }

    private byte[] buildAdbPacket(int command, int arg0, int arg1, byte[] data) {
        int checksum = 0;
        for (byte b : data) {
            checksum += (b & 0xFF);
        }
        ByteBuffer buffer = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(command);
        buffer.putInt(arg0);
        buffer.putInt(arg1);
        buffer.putInt(data.length);
        buffer.putInt(checksum);
        buffer.putInt(command ^ 0xFFFFFFFF);
        buffer.put(data);
        return buffer.array();
    }
}