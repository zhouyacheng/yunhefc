# 后端基础镜像 v2：在 v1（eclipse-temurin:21-jre + curl/nc/netstat/vim）上预装 iputils-ping。
# 仅 linux/amd64（与 CI、生产一致）。
#
# 构建与推送：
#   docker buildx build --platform linux/amd64 --load \
#     -f deploy/temurin-jre-v2.Dockerfile \
#     -t registry.cn-shanghai.aliyuncs.com/zyc1013/eclipse-temurin:21-jre-v2 deploy
#   docker push registry.cn-shanghai.aliyuncs.com/zyc1013/eclipse-temurin:21-jre-v2
FROM registry.cn-shanghai.aliyuncs.com/zyc1013/eclipse-temurin:21-jre-v1

# 生产排障用 ping；Docker 默认授予的 CAP_NET_RAW 对非 root（10001）同样生效。
RUN apt-get update \
    && apt-get install -y --no-install-recommends iputils-ping \
    && rm -rf /var/lib/apt/lists/*
