package com.example.demo.listener;

import com.example.demo.engine.JMDownloadEngine;
import com.example.demo.util.SafeDeliveryUtil;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.File;
import java.net.URI;

@Component
public class BotListener {

    private WebSocketClient client;
    private final String BASE_PATH = "./downloads/";

    @PostConstruct
    public void init() {
        try {
            // 🌟 直接连接到你本地 NapCatQQ 开启的正向 WebSocket 端口
            client = new WebSocketClient(new URI("ws://127.0.0.1:3001?access_token=KlcGH7eVWT4EPCYc")) {
                @Override
                public void onOpen(ServerHandshake handshakedata) {
                    System.out.println("✅ 已成功连接到 NapCatQQ WebSocket!");
                }

                @Override
                public void onMessage(String message) {
                    try {
                        JSONObject json = new JSONObject(message);

                        // 过滤非群聊的普通文本消息
                        if (!"message".equals(json.optString("post_type")) ||
                                !"group".equals(json.optString("message_type"))) {
                            return;
                        }

                        String text = json.optString("raw_message", "").trim();
                        long groupId = json.optLong("group_id");

                        if (text.startsWith("#fetch")) {
                            handleFetchCommand(text, groupId);
                        }
                    } catch (Exception e) {
                        // 忽略非 JSON 格式的心跳包等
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

    // 🌟 封装的异步回复方法，效果等同于之前的 event.replyAsync()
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


    // 🌟 利用 NapCat 直接把本地文件上传到 QQ 群
    private void uploadGroupFile(long groupId, String absolutePath, String fileName) {
        if (client != null && client.isOpen()) {
            JSONObject payload = new JSONObject();
            payload.put("action", "upload_group_file"); // 调用上传群文件 API

            JSONObject params = new JSONObject();
            params.put("group_id", groupId);
            params.put("file", absolutePath); // NapCat 需要知道文件的本地绝对路径
            params.put("name", fileName);     // 在群文件里显示的名字

            payload.put("params", params);
            client.send(payload.toString());
        }
    }
    // ===============================================
    // 下面是你的核心业务逻辑，完全保持原样未做任何改动
    // ===============================================
    private void handleFetchCommand(String text, long groupId) {
        String albumId = text.replace("#fetch", "").trim();

        if (albumId.isEmpty()) {
            replyAsync(groupId, "⚠️ 指令错误！格式：#fetch [漫画ID]");
            return;
        }

        replyAsync(groupId, "⏳ 收到请求，正在解析漫画 " + albumId + "...\n(提示：解析可能需要1-2分钟，请勿重复发送指令)");

        new Thread(() -> {
            try {
                String taskName = "temp_" + albumId + "_" + System.currentTimeMillis();
                File taskFolder = new File(BASE_PATH + taskName);

                JMDownloadEngine.INSTANCE.downloadForBot(albumId, taskFolder, logMsg -> {
                    System.out.println("[引擎日志]: " + logMsg);
                    return kotlin.Unit.INSTANCE;
                });

                if (!taskFolder.exists() || taskFolder.listFiles() == null || taskFolder.listFiles().length == 0) {
                    replyAsync(groupId, "❌ 线路异常或该 ID 漫画不存在，下载失败。");
                    return;
                }

                // 加密压缩
                String zipName = albumId + "_" + (int)(Math.random() * 9000 + 1000) + ".zip";
                String zipPath = BASE_PATH + zipName;
                String password = "jm" + albumId.substring(Math.max(0, albumId.length() - 3));

                boolean success = SafeDeliveryUtil.compressAndEncrypt(
                        taskFolder.getAbsolutePath(),
                        zipPath,
                        password
                );

                if (success) {
                    // 1. 先发消息告诉群友密码和进度
                    replyAsync(groupId, "✅ 解析打包成功！\n🔑 解压密码：" + password + "\n🚀 正在利用官方加速节点上传至群文件，请稍候...");

                    // 2. 获取文件的绝对路径
                    File zipFile = new File(zipPath);
                    String absolutePath = zipFile.getAbsolutePath();

                    // 3. 呼叫 NapCat 把文件传到群里 (白嫖腾讯带宽)
                    uploadGroupFile(groupId, absolutePath, zipName);

                } else {
                    replyAsync(groupId, "❌ 压缩打包过程中发生异常。");
                }
            } catch (Exception e) {
                replyAsync(groupId, "❌ 发生致命错误: " + e.getMessage());
            }
        }).start();
    }
}