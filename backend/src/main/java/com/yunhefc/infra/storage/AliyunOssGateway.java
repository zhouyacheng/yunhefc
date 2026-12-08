package com.yunhefc.infra.storage;

import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.ResponseHeaderOverrides;
import com.yunhefc.common.time.ShanghaiTime;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Date;

public class AliyunOssGateway implements OssGateway {

    private final OSS client;
    private final String bucket;

    public AliyunOssGateway(OssProperties properties) {
        this.client = new OSSClientBuilder().build(
                properties.getEndpoint(), properties.getAccessKeyId(), properties.getAccessKeySecret());
        this.bucket = properties.getBucket();
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(content.length);
        metadata.setContentType(contentType);
        client.putObject(bucket, objectKey, new ByteArrayInputStream(content), metadata);
    }

    @Override
    public String signedUrlWithOptions(String objectKey, SignedUrlOptions options) {
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, objectKey, HttpMethod.GET);
        request.setExpiration(Date.from(options.expiresAt().atZone(ShanghaiTime.ZONE).toInstant()));
        if (options.process() != null && !options.process().isBlank()) {
            request.setProcess(options.process());
        }
        if (options.cacheControl() != null && !options.cacheControl().isBlank()) {
            ResponseHeaderOverrides overrides = new ResponseHeaderOverrides();
            overrides.setCacheControl(options.cacheControl());
            request.setResponseHeaders(overrides);
        }
        return client.generatePresignedUrl(request).toString();
    }

    @Override
    public boolean exists(String objectKey) {
        return client.doesObjectExist(bucket, objectKey);
    }

    @Override
    public byte[] getObject(String objectKey) {
        try (OSSObject object = client.getObject(bucket, objectKey);
             InputStream content = object.getObjectContent()) {
            return content.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        client.deleteObject(bucket, objectKey);
    }

    public void shutdown() {
        client.shutdown();
    }
}
