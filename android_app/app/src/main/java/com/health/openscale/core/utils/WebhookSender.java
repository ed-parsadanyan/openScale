package com.health.openscale.core.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.util.Log;
import android.widget.Toast;

import com.health.openscale.core.OpenScale;
import com.health.openscale.core.datatypes.ScaleMeasurement;
import com.health.openscale.core.datatypes.ScaleUser;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public class WebhookSender {
    private static final String TAG = "OpenScaleWebhook";

    public static void send(final Context context, final ScaleMeasurement measurement, final String deviceName) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final String webhookUrl = prefs.getString("webhook_url", "");
        
        if (webhookUrl.isEmpty()) {
            return;
        }

        final String macAddress = prefs.getString("bluetooth_hw_address", "unknown");
        
        // Create a Handler to display messages on the main UI Thread
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ScaleUser user = OpenScale.getInstance().getSelectedScaleUser();
                    JSONObject json = new JSONObject();
                    
                    json.put("device_model", deviceName);
                    json.put("mac_address", macAddress);
                    
                    JSONObject userJson = new JSONObject();
                    for (Field field : user.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers())) continue;
                        field.setAccessible(true);
                        Object value = field.get(user);
                        if (value != null) {
                            if (value instanceof java.util.Date) {
                                userJson.put(field.getName(), ((java.util.Date) value).getTime());
                            } else if (value instanceof Enum) {
                                userJson.put(field.getName(), ((Enum) value).name()); 
                            } else {
                                userJson.put(field.getName(), value);
                            }
                        }
                    }
                    userJson.put("calculated_age", user.getAge());
                    json.put("user_data", userJson);
                    
                    for (Field field : measurement.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers())) continue;
                        field.setAccessible(true);
                        Object value = field.get(measurement);
                        if (value != null) {
                            if (value instanceof java.util.Date) {
                                json.put(field.getName(), ((java.util.Date) value).getTime());
                            } else if (value instanceof Enum) {
                                json.put(field.getName(), ((Enum) value).name());
                            } else {
                                json.put(field.getName(), value);
                            }
                        }
                    }

                    URL url = new URL(webhookUrl);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setRequestProperty("Content-Type", "application/json; utf-8");
                    conn.setRequestProperty("Accept", "application/json");
                    
                    // Set connection and read timeouts of 5 seconds to avoid blocking the app
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setDoOutput(true);

                    OutputStream os = conn.getOutputStream();
                    os.write(json.toString().getBytes("utf-8"));
                    os.close();

                    final int responseCode = conn.getResponseCode();
                    Log.d(TAG, "Webhook sent. Response: " + responseCode);
                    
                    // Notify the user of a successful sync or HTTP error
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (responseCode >= 200 && responseCode < 300) {
                                Toast.makeText(context, "Data Synced! ", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(context, "HTTP Error: " + responseCode, Toast.LENGTH_LONG).show();
                            }
                        }
                    });

                } catch (final Exception e) {
                    Log.e(TAG, "Webhook failed", e);
                    
                    // Display the exact error message on the screen
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }
}
