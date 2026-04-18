package com.example.demo.listener;

import com.example.demo.util.SafeDeliveryUtil;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.URI;

@Component
public class BotListener {

    private WebSocketClient client;
    private final String BASE_PATH = "./downloads/";

    @PostConstruct
    public void init() {
        try {
            // 🌟 1. 连接到 NapCatQQ (保留了你的 token)
            client = new WebSocketClient(new URI("ws://127.0.0.1:3001?access_token=KlcGH7eVWT4EPCYc")) {
                @Override
                public void onOpen(ServerHandshake handshakedata) {
                    System.out.println("✅ 已成功连接到 NapCatQQ WebSocket!");
                }

                @Override
                public void onMessage(String message) {
                    try {
                        JSONObject json = new JSONObject(message);

                        if (!"message".equals(json.optString("post_type")) ||
                                !"group".equals(json.optString("message_type"))) {
                            return;
                        }

                        String text = json.optString("raw_message", "").trim();
                        long groupId = json.optLong("group_id");

                        // 捕捉 #fetch 指令
                        if (text.startsWith("#fetch")) {
                            handleFetchCommand(text, groupId);
                        }
                    } catch (Exception e) {
                        // 忽略非 JSON 格式的心跳包
                    }
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    System.out.println("⚠️ WebSocket 连接断开: " + reason);
                }

                @Override
                public void onError(Exception ex) {
                    ex.printStackTrace();
                }
            };
            client.connect();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // 发送群文本消息
    private void replyAsync(long groupId, String text) {
        if (client != null && client.isOpen()) {
            JSONObject payload = new JSONObject();
            payload.put("action", "send_group_msg");

            JSONObject params = new JSONObject();
            params.put("group_id", groupId);
            params.put("message", text);

            payload.put("params", params);
            client.send(payload.toString());
        }
    }

    // 上传群文件
    private void uploadGroupFile(long groupId, String absolutePath, String fileName) {
        if (client != null && client.isOpen()) {
            JSONObject payload = new JSONObject();
            payload.put("action", "upload_group_file");

            JSONObject params = new JSONObject();
            params.put("group_id", groupId);
            params.put("file", absolutePath);
            params.put("name", fileName);

            payload.put("params", params);
            client.send(payload.toString());
        }
    }

    // ===============================================
    // 🌟 核心业务：接收指令 -> 调 Python -> 压缩 -> 发群文件
    // ===============================================
    private void handleFetchCommand(String text, long groupId) {
        String albumId = text.replace("#fetch", "").trim();

        if (albumId.isEmpty()) {
            replyAsync(groupId, "⚠️ 指令错误！格式：#fetch [漫画ID]");
            return;
        }

        replyAsync(groupId, "⏳ 收到请求，正在唤醒极速 Python 引擎开始下载...\n(与小程序保持同等速度，请稍候)");

        new Thread(() -> {
            try {
                String taskName = "temp_" + albumId + "_" + System.currentTimeMillis();
                File taskFolder = new File(BASE_PATH + taskName);

                if (!taskFolder.exists()) {
                    taskFolder.mkdirs();
                }

                // 1. 利用 Java 直接执行你 bbb.py 的核心 Python 代码
                String pythonScript =
                        "import jmcomic\n" +
                                "import os\n" +
                                "os.chdir(r'" + taskFolder.getAbsolutePath() + "')\n" +
                                "jmcomic.download_album('" + albumId + "')";

                ProcessBuilder pb = new ProcessBuilder("python", "-c", pythonScript);
                pb.redirectErrorStream(true);
                Process process = pb.start();

                // 实时读取 Python 引擎的输出日志，防止阻塞
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "GBK"));
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[JMComic原生引擎]: " + line);
                }
                process.waitFor();

                // 2. 检查 Python 是否下载成功
                if (taskFolder.listFiles() == null || taskFolder.listFiles().length == 0) {
                    replyAsync(groupId, "❌ Python 引擎下载失败或该相册不存在，请查看后台控制台日志。");
                    return;
                }

                // 3. 加密压缩
                String zipName = albumId + "_" + (int)(Math.random() * 9000 + 1000) + ".zip";
                String zipPath = BASE_PATH + zipName;
                String password = "jm" + albumId.substring(Math.max(0, albumId.length() - 3));

                boolean success = SafeDeliveryUtil.compressAndEncrypt(
                        taskFolder.getAbsolutePath(),
                        zipPath,
                        password
                );

                if (success) {
                    // 4. 发送密码并直接上传至群文件
                    replyAsync(groupId, "✅ 解析打包成功！\n🔑 解压密码：" + password + "\n🚀 正在利用官方加速节点上传至群文件，请稍候...");

                    File zipFile = new File(zipPath);
                    uploadGroupFile(groupId, zipFile.getAbsolutePath(), zipName);
                } else {
                    replyAsync(groupId, "❌ 压缩打包过程中发生异常。");
                }
            } catch (Exception e) {
                replyAsync(groupId, "❌ 发生致命错误: " + e.getMessage());
            }
        }).start();
    }
}