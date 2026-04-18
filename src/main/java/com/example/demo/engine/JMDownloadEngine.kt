package com.example.demo.engine // ⚠️这里一定要换成你真实的包名！比如 com.bot.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.imageio.ImageIO

import kotlinx.coroutines.*
import java.util.concurrent.Executors

// ==========================================
// 1. 密码学工具 (已替换为 Java 标准的 java.util.Base64)
// ==========================================
object JmCrypto {
    private const val APP_TOKEN_SECRET = "18comicAPP"
    private const val APP_DATA_SECRET = "185Hcomic3PAPP7R"
    private const val API_DOMAIN_SERVER_SECRET = "diosfjckwpqpdfjkvnqQjsik"
    private const val APP_VERSION = "2.0.6"

    fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun getTokens(ts: Long): Pair<String, String> {
        val tokenparam = "$ts,$APP_VERSION"
        val token = md5("$ts$APP_TOKEN_SECRET")
        return Pair(token, tokenparam)
    }

    fun decodeRespData(encodedData: String, ts: Long): String {
        // 【关键更改】：使用 Java 标准 Base64
        val dataB64 = Base64.getDecoder().decode(encodedData)
        val keyStr = md5("$ts$APP_DATA_SECRET")
        val key = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "AES")

        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key)
        return String(cipher.doFinal(dataB64), Charsets.UTF_8)
    }

    fun decodeDomainData(encodedData: String): String {
        // 【关键更改】：使用 Java 标准 Base64
        val dataB64 = Base64.getDecoder().decode(encodedData)
        val keyStr = md5(API_DOMAIN_SERVER_SECRET)
        val key = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "AES")

        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key)
        return String(cipher.doFinal(dataB64), Charsets.UTF_8)
    }
}

// ==========================================
// 2. 图片拼接反爬器 (已替换为 Java AWT 的 BufferedImage)
// ==========================================
object JmScramble {
    fun getSplitNum(scrambleId: Int, aid: Int, filename: String): Int {
        if (aid < scrambleId) return 0
        if (aid < 268850) return 10

        val x = if (aid < 421926) 10 else 8
        val s = JmCrypto.md5("$aid$filename")
        val charCode = s.last().code
        var num = charCode % x
        num = num * 2 + 2
        return num
    }

    fun decodeImage(src: BufferedImage, num: Int): BufferedImage {
        if (num <= 1) return src

        val w = src.width
        val h = src.height
        // 【关键更改】：使用 BufferedImage 替代 Android 的 Bitmap
        val dest = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g2d = dest.createGraphics()

        val over = h % num
        val blockHeight = h / num

        for (i in 0 until num) {
            val destY = i * blockHeight
            var destH = blockHeight
            val srcIndex = num - 1 - i
            val srcY = srcIndex * blockHeight
            var srcH = blockHeight

            if (i == num - 1) destH += over
            if (srcIndex == num - 1) srcH += over

            // 【关键更改】：使用 Java AWT 的 drawImage 进行切片拼图
            g2d.drawImage(src, 0, destY, w, destY + destH, 0, srcY, w, srcY + srcH, null)
        }
        g2d.dispose()
        return dest
    }
}

// ==========================================
// 3. 核心下载引擎
// ==========================================
object JMDownloadEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS) // 🌟 连不上服务器的容忍时间延长到 60 秒
        .readTimeout(120, TimeUnit.SECONDS)   // 🌟 下载单张图片慢的容忍时间延长到两分钟
        .build()

    private val fallbackApiDomains = listOf("www.cdnaspa.vip", "www.cdnaspa.club")
    private const val IMG_DOMAIN = "cdn-msp.jmapiproxy1.cc"

    private val domainServerUrls = listOf(
        "https://rup4a04-c01.tos-ap-southeast-1.bytepluses.com/newsvr-2025.txt",
        "https://rup4a04-c02.tos-cn-hongkong.bytepluses.com/newsvr-2025.txt"
    )
    private var dynamicApiDomains: List<String>? = null

    private fun getWorkingDomains(onLog: (String) -> Unit): List<String> {
        if (dynamicApiDomains != null) return dynamicApiDomains!!

        onLog("🔄 正在向云端节点请求最新可用 API 域名...")
        for (url in domainServerUrls) {
            try {
                val request = Request.Builder().url(url).build()
                val response = client.newCall(request).execute()
                var text = response.body?.string() ?: ""

                while (text.isNotEmpty() && text.first().code > 127) {
                    text = text.substring(1)
                }

                val decryptedJson = JmCrypto.decodeDomainData(text)
                val jsonObj = JSONObject(decryptedJson)
                val servers = jsonObj.getJSONArray("Server")
                val domains = mutableListOf<String>()
                for (i in 0 until servers.length()) {
                    domains.add(servers.getString(i))
                }
                dynamicApiDomains = domains
                onLog("✅ 获取最新云端域名成功: $domains")
                return domains
            } catch (e: Exception) {
                onLog("⚠️ 节点 $url 连接超时或失败")
            }
        }
        onLog("⚠️ 云端节点全部失效，退回内置备用域名")
        return fallbackApiDomains
    }

    // ==========================================
    // 整本下载入口 (已移除 Android 专用的 autoPdf)
    // ==========================================
    suspend fun downloadAlbum(albumId: String, baseSaveDir: File, onLog: (String) -> Unit) = withContext(Dispatchers.IO) {
        val ts = System.currentTimeMillis() / 1000
        val (token, tokenParam) = JmCrypto.getTokens(ts)
        val domainsToTry = getWorkingDomains(onLog)

        var rawJson = ""
        onLog("🔍 正在解析漫画信息 (ID: $albumId)...")

        for (domain in domainsToTry) {
            val url = "https://$domain/album?id=$albumId"
            val request = Request.Builder()
                .url(url)
                .addHeader("token", token)
                .addHeader("tokenparam", tokenParam)
                .addHeader("user-agent", "Mozilla/5.0 (Linux; Android 9; V1938CT Build/PQ3A.190705.11211812; wv) AppleWebKit/537.36")
                .build()

            try {
                val response = client.newCall(request).execute()
                val body = response.body?.string() ?: ""
                if (body.trim().startsWith("{")) {
                    rawJson = body
                    onLog("✅ 成功连上服务器: $domain")
                    break
                } else {
                    onLog("⚠️ 线路 $domain 触发人机验证盾")
                }
            } catch (e: Exception) {
                onLog("⚠️ 线路 $domain 请求失败: ${e.javaClass.simpleName}")
            }
        }

        if (rawJson.isEmpty()) {
            onLog("❌ 所有 API 线路均失效。请确认 VPN 是否已配置为全局代理模式。")
            return@withContext
        }

        try {
            val jsonObj = JSONObject(rawJson)
            if (jsonObj.getInt("code") != 200) {
                onLog("❌ 获取漫画信息失败，状态码: ${jsonObj.getInt("code")}")
                return@withContext
            }

            val encryptedData = jsonObj.getString("data")
            val decryptedStr = JmCrypto.decodeRespData(encryptedData, ts)
            val albumData = JSONObject(decryptedStr)

            val albumName = albumData.optString("name", "Unknown_$albumId")
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val seriesArray = albumData.optJSONArray("series")

            if (seriesArray == null || seriesArray.length() == 0) {
                onLog("📖 检测到单行本: [$albumName]，直接开始下载...")
                val saveDir = File(baseSaveDir, albumName)
                downloadChapter(albumId, saveDir, domainsToTry, onLog)
            } else {
                onLog("📚 漫画 [$albumName] 共有 ${seriesArray.length()} 个章节。")
                for (i in 0 until seriesArray.length()) {
                    val chapterObj = seriesArray.getJSONObject(i)
                    val chapterId = chapterObj.getString("id")
                    val chapterSort = chapterObj.optString("sort", (i + 1).toString())
                    val chapterName = chapterObj.optString("name", "第${chapterSort}话")
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")

                    onLog("⏳ 准备下载章节: $chapterName (ID: $chapterId)")
                    val saveDir = File(baseSaveDir, "$albumName/$chapterName")
                    downloadChapter(chapterId, saveDir, domainsToTry, onLog)
                }
                onLog("🎉 漫画 [$albumName] 全集下载完成！")
            }
        } catch (e: Exception) {
            onLog("❌ 解析漫画目录异常: ${e.message}")
        }
    }

    private suspend fun downloadChapter(chapterId: String, saveDir: File, domainsToTry: List<String>, onLog: (String) -> Unit) {
        val ts = System.currentTimeMillis() / 1000
        val (token, tokenParam) = JmCrypto.getTokens(ts)

        var rawJson = ""
        for (domain in domainsToTry) {
            val url = "https://$domain/chapter?id=$chapterId"
            val request = Request.Builder()
                .url(url)
                .addHeader("token", token)
                .addHeader("tokenparam", tokenParam)
                .addHeader("user-agent", "Mozilla/5.0 (Linux; Android 9; wv) AppleWebKit/537.36")
                .build()

            try {
                val response = client.newCall(request).execute()
                val body = response.body?.string() ?: ""
                if (body.trim().startsWith("{")) {
                    rawJson = body
                    break
                }
            } catch (e: Exception) { continue }
        }

        if (rawJson.isEmpty()) return

        try {
            val jsonObj = JSONObject(rawJson)
            if (jsonObj.getInt("code") != 200) return

            val encryptedData = jsonObj.getString("data")
            val decryptedStr = JmCrypto.decodeRespData(encryptedData, ts)
            val chapterData = JSONObject(decryptedStr)

            val scrambleId = chapterData.optInt("scramble_id", 220980)
            val imagesArray = chapterData.getJSONArray("images")

            if (!saveDir.exists()) saveDir.mkdirs()

            for (i in 0 until imagesArray.length()) {
                val filenameWithSuffix = imagesArray.getString(i)
                val filename = filenameWithSuffix.substringBeforeLast(".")
                val imgUrl = "https://$IMG_DOMAIN/media/photos/$chapterId/$filenameWithSuffix"

                onLog("📥 下载中 (${i+1}/${imagesArray.length()}): $filenameWithSuffix")

                var bytes: ByteArray? = null
                for (retry in 1..3) { // 🌟 失败最多重试 3 次
                    try {
                        val imgReq = Request.Builder().url(imgUrl).build()
                        val imgResp = client.newCall(imgReq).execute()
                        bytes = imgResp.body?.bytes()
                        if (bytes != null) break // 🌟 下载成功，跳出重试循环
                    } catch (e: Exception) {
                        if (retry == 3) throw Exception("图片 $filenameWithSuffix 重试 3 次依然超时挂掉啦")
                        onLog("⚠️ 图片 $filenameWithSuffix 卡住了，正在进行第 $retry 次重试...")
                        Thread.sleep(2000) // 🌟 歇 2 秒再试
                    }
                }
                if (bytes == null) continue

                val destFile = File(saveDir, "${filename}.jpg")

                if (imgUrl.endsWith(".gif")) {
                    FileOutputStream(destFile).use { it.write(bytes) }
                    continue
                }

                // 【关键更改】：使用 ImageIO 读取和写入字节流
                val srcBitmap = ImageIO.read(ByteArrayInputStream(bytes)) ?: continue
                val splitNum = JmScramble.getSplitNum(scrambleId, chapterId.toInt(), filename)
                val decodedBitmap = JmScramble.decodeImage(srcBitmap, splitNum)

                ImageIO.write(decodedBitmap, "jpg", destFile)

                // 刷新内存 (相当于安卓的 recycle())
                srcBitmap.flush()
                decodedBitmap.flush()
            }
            onLog("✅ 下载完毕！\n📁 路径: ${saveDir.absolutePath}")

        } catch (e: Exception) {
            onLog("❌ 章节解析或下载发生异常: ${e.message}")
        }
    }

    // 专门给 Java 机器人调用的同步封装方法
    fun downloadForBot(albumId: String, saveDir: File, onLog: (String) -> Unit) {
        // 使用 runBlocking 桥接协程和同步代码
        kotlinx.coroutines.runBlocking {
            downloadAlbum(albumId, saveDir, onLog)
        }
    }
}