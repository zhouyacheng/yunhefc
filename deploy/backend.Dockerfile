# 构建上下文为仓库根目录：
#   docker build -f deploy/backend.Dockerfile -t yunhefc-backend:sha-<7> .
# CI 先执行 ./mvnw verify，target/ 下得到 boot jar。
# 基础镜像见 deploy/temurin-jre-v1.Dockerfile：预装 curl/nc/netstat/vim，apt 源已切阿里云。
FROM registry.cn-shanghai.aliyuncs.com/zyc1013/eclipse-temurin:21-jre-v1 AS runtime

# 生产排障用 ping（iputils-ping 带 cap_net_raw 文件能力，10001 非 root 用户可用）；
# 置于 COPY jar 之前以复用层缓存，apt 源已由基础镜像切换为阿里云。
RUN apt-get update \
    && apt-get install -y --no-install-recommends iputils-ping \
    && rm -rf /var/lib/apt/lists/*

COPY --chown=10001:10001 backend/target/*.jar /app/
# 只允许一个 boot jar；出现 classifier/sources jar 时构建直接失败，避免拷错产物。
RUN set -- /app/*.jar; [ "$#" -eq 1 ] || { echo "expected exactly one jar, got $#"; exit 1; }; mv "$1" /app/app.jar

WORKDIR /app
USER 10001:10001
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
