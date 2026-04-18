package com.example.demo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 获取项目根目录下的 downloads 文件夹的绝对路径
        String downloadsPath = new File("downloads").getAbsolutePath() + File.separator;

        // 将请求路径 /dl/** 映射到本地的 downloads 文件夹
        // 注意 file: 前缀是必须的，代表这是一个系统文件路径
        registry.addResourceHandler("/dl/**")
                .addResourceLocations("file:" + downloadsPath);
    }
}