package com.yunhefc.infra.storage;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * dev/test 的内存实现；对象只在本进程内可见，进程重启即清空。
 */
public class InMemoryOssGateway implements OssGateway {

    private record StoredObject(byte[] content, String contentType) {
    }

    private final Map<String, StoredObject> objects = new ConcurrentHashMap<>();
    private final Set<String> failingDeletes = ConcurrentHashMap.newKeySet();

    /**
     * 让下一次删除指定对象抛错，供集成测试验证 best-effort 删除的降级路径。
     */
    public void failDeleteOn(String objectKey) {
        failingDeletes.add(objectKey);
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        objects.put(objectKey, new StoredObject(content.clone(), contentType));
    }

    @Override
    public String signedUrlWithOptions(String objectKey, SignedUrlOptions options) {
        if (options.process() == null || options.process().isBlank()) {
            return "mock://oss/" + objectKey;
        }
        return "mock://oss/" + objectKey + "?x-oss-process=" + options.process();
    }

    @Override
    public boolean exists(String objectKey) {
        return objects.containsKey(objectKey);
    }

    @Override
    public byte[] getObject(String objectKey) {
        StoredObject object = objects.get(objectKey);
        if (object == null) {
            throw new IllegalArgumentException("object not found: " + objectKey);
        }
        return object.content().clone();
    }

    public String contentType(String objectKey) {
        StoredObject object = objects.get(objectKey);
        return object == null ? null : object.contentType();
    }

    @Override
    public void deleteObject(String objectKey) {
        if (failingDeletes.remove(objectKey)) {
            throw new IllegalStateException("mock oss delete failure: " + objectKey);
        }
        objects.remove(objectKey);
    }

    public void shutdown() {
        // 内存实现无外部资源。
    }
}
