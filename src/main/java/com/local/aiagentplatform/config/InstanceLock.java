package com.local.aiagentplatform.config;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@Component
@DependsOn("dataStorageInitializer")
public class InstanceLock {

    private final DataStorageInitializer initializer;

    private FileChannel channel;
    private FileLock lock;

    public InstanceLock(DataStorageInitializer initializer) {
        this.initializer = initializer;
    }

    public void acquire() {
        Path lockFile = initializer.getRootPath().resolve(".instance.lock");

        try {
            Files.createDirectories(lockFile.getParent());

            channel = FileChannel.open(
                    lockFile,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE
            );

            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException e) {
                lock = null;
            }

            if (lock == null) {
                channel.close();
                channel = null;
                throw new IllegalStateException(
                        "程序已经在运行，请勿重复启动"
                );
            }

        } catch (IOException e) {
            throw new IllegalStateException("无法获取程序运行锁", e);
        }
    }

    public void release() {
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }

            if (channel != null && channel.isOpen()) {
                channel.close();
            }
        } catch (IOException e) {
            throw new IllegalStateException("释放程序运行锁失败", e);
        }
    }
    @PostConstruct
    public void initialize() {
        acquire();
    }

    @PreDestroy
    public void destroy() {
        release();
    }
}

