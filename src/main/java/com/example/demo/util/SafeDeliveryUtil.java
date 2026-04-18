package com.example.demo.util; // 记得改成你自己的包名

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import java.io.File;

public class SafeDeliveryUtil {

    /**
     * 将下载好的漫画文件夹打包成带 AES-256 密码的 ZIP 文件
     *
     * @param sourceFolderPath 要压缩的源文件夹路径
     * @param destZipFilePath  输出的 zip 文件路径 (例如: ./downloads/1226031.zip)
     * @param password         解压密码
     * @return boolean 是否打包成功
     */
    public static boolean compressAndEncrypt(String sourceFolderPath, String destZipFilePath, String password) {
        try {
            File sourceFolder = new File(sourceFolderPath);
            if (!sourceFolder.exists() || !sourceFolder.isDirectory()) {
                System.err.println("源文件夹不存在或不是目录！");
                return false;
            }

            // 配置 Zip4j 的军工级加密参数
            ZipParameters zipParameters = new ZipParameters();
            zipParameters.setEncryptFiles(true);
            zipParameters.setEncryptionMethod(EncryptionMethod.AES);
            zipParameters.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);

            // 执行加密压缩
            ZipFile zipFile = new ZipFile(destZipFilePath, password.toCharArray());
            zipFile.addFolder(sourceFolder, zipParameters);

            // 核心防风控：压缩完成后，立刻销毁本地的原图文件夹！
            deleteDirectory(sourceFolder);

            return true;
        } catch (Exception e) {
            System.err.println("❌ 加密打包失败: " + e.getMessage());
            return false;
        }
    }

    // 递归删除文件夹的辅助方法
    private static void deleteDirectory(File directoryToBeDeleted) {
        File[] allContents = directoryToBeDeleted.listFiles();
        if (allContents != null) {
            for (File file : allContents) {
                deleteDirectory(file);
            }
        }
        directoryToBeDeleted.delete();
    }
}