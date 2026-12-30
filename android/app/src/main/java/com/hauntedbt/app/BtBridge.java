package com.hauntedbt.app;

import android.app.Activity;
import android.bluetooth.*;
import android.content.Intent;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

@SuppressWarnings("MissingPermission")
class BtBridge {
    private static final UUID ID = UUID.fromString("7b1f3c52-9d4e-4a8b-a1c6-2f5e8d90b3a7");
    private final Activity act;
    private final WebView web;
    private final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
    private final Map<String, Peer> peers = new ConcurrentHashMap<>();
    private BluetoothServerSocket server;

    BtBridge(Activity a, WebView w) { act = a; web = w; }

    private class Peer {
        final BluetoothSocket socket;
        final ExecutorService writer = Executors.newSingleThreadExecutor();
        Peer(BluetoothSocket s) { socket = s; }
        void start(String id) {
            new Thread(() -> {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null)
                        js("HDNet.recv(" + JSONObject.quote(id) + "," + JSONObject.quote(line) + ")");
                } catch (IOException ignored) { }
                if (peers.remove(id, this)) event("lost", id, "Bluetooth connection toot gaya");
                close();
            }).start();
        }
        void send(String s) {
            if (writer.isShutdown()) return;
            writer.execute(() -> {
                try { socket.getOutputStream().write((s + "\n").getBytes(StandardCharsets.UTF_8)); }
                catch (IOException e) { close(); }
            });
        }
        void close() {
            writer.shutdown();
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    private void js(String code) { act.runOnUiThread(() -> web.evaluateJavascript(code, null)); }
    private void event(String type, String id, String text) {
        js("HDNet.event(" + JSONObject.quote(type) + "," + JSONObject.quote(id) + "," + JSONObject.quote(text) + ")");
    }
    private boolean ready() {
        try {
            if (bt != null && bt.isEnabled()) return true;
            event("info", "", "Bluetooth ON karo");
        } catch (SecurityException e) { event("info", "", "Bluetooth permission do"); }
        return false;
    }

    @JavascriptInterface public synchronized void host() {
        stop();
        if (!ready()) return;
        try {
            server = bt.listenUsingRfcommWithServiceRecord("HauntedDorm", ID);
        } catch (IOException | SecurityException e) { event("info", "", "Host start nahi hua"); return; }
        final BluetoothServerSocket ss = server;
        event("info", "", "Host ready. Friends ab judein, phir Multiplayer me Create Room dabao.");
        new Thread(() -> {
            try {
                while (true) {
                    BluetoothSocket s = ss.accept();
                    String id = s.getRemoteDevice().getAddress();
                    Peer p = new Peer(s);
                    peers.put(id, p);
                    p.start(id);
                    event("joined", id, "Friend juda (" + peers.size() + ")");
                }
            } catch (IOException ignored) { }
        }).start();
    }

    @JavascriptInterface public String paired() {
        JSONArray out = new JSONArray();
        try {
            if (ready()) for (BluetoothDevice d : bt.getBondedDevices())
                out.put(new JSONObject().put("name", d.getName()).put("mac", d.getAddress()));
        } catch (JSONException | SecurityException ignored) { }
        return out.toString();
    }

    @JavascriptInterface public void connect(String mac) {
        stop();
        if (!ready()) return;
        event("info", "", "Jud rahe hain...");
        new Thread(() -> {
            BluetoothSocket s = null;
            try {
                s = bt.getRemoteDevice(mac).createRfcommSocketToServiceRecord(ID);
                s.connect();
                Peer p = new Peer(s);
                peers.put("host", p);
                event("connected", "host", "Jud gaye! Multiplayer kholo aur host ka room JOIN karo.");
                p.start("host");
            } catch (IOException | SecurityException e) {
                try { if (s != null) s.close(); } catch (IOException ignored) { }
                event("info", "", "Connect fail. Friend ne Host dabaya hai?");
            }
        }).start();
    }

    @JavascriptInterface public void send(String id, String data) {
        Peer p = peers.get(id);
        if (p != null) p.send(data);
    }

    @JavascriptInterface public void settings() { act.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }

    synchronized void stop() {
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        server = null;
        for (Peer p : peers.values()) p.close();
        peers.clear();
    }
}
