# Repo ke root se build karo (image ko communication/ module bhi chahiye):
#   docker build -f coreEngine/Dockerfile .
#
# Image chhota rakhne ke liye: Alpine base + jlink se bana apna chhota Java runtime
# (poora JRE nahi, sirf woh modules jo app aur OpenTelemetry agent ko chahiye).

# ---------- 1. Builder: code compile karke JAR banata hai ----------
FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /app

# Pehle sirf pom files copy - taaki jab tak pom na badle, dependencies ka download Docker cache se ho jaaye.
COPY pom.xml .
COPY communication/pom.xml communication/
COPY coreEngine/pom.xml coreEngine/
RUN mvn -q -pl coreEngine -am dependency:go-offline -DexcludeArtifactIds=communication || true

COPY communication/src communication/src
COPY coreEngine/src coreEngine/src

# Chalne layak JAR banao (tests CI me chalte hain, yahan skip)
RUN mvn -B -pl coreEngine -am clean package -DskipTests \
    && cp coreEngine/target/*.jar /app/app.jar


# ---------- 2. jlink: sirf zaroori modules wala Java runtime ----------
# Alpine (musl) JDK se banao, kyunki runtime bhi Alpine hai.
FROM eclipse-temurin:21-jdk-alpine AS jre

WORKDIR /build
COPY --from=builder /app/app.jar app.jar

# jdeps JAR ki dependencies dekh ke modules batata hai. Kuch modules jdeps nahi pakad paata
# (reflection / agent / TLS / Kafka SASL / DNS), isliye woh hamesha jodte hain.
# jdeps fail ho to sirf yahi list - isme Spring + JPA + Kafka + Redis + AWS SDK ke liye sab hai.
RUN jar xf app.jar \
    && DETECTED="$(jdeps --ignore-missing-deps -q --recursive --multi-release 21 --print-module-deps \
         --class-path 'BOOT-INF/lib/*' BOOT-INF/classes 2>/dev/null || true)" \
    && ALWAYS="java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.charsets,jdk.crypto.ec,jdk.jfr,jdk.management,jdk.naming.dns,jdk.net,jdk.unsupported,jdk.zipfs" \
    && MODULES="$(echo "${DETECTED},${ALWAYS}" | tr ',' '\n' | grep -v '^$' | sort -u | tr '\n' ',' | sed 's/,$//')" \
    && echo "jlink modules: ${MODULES}" \
    && jlink --add-modules "${MODULES}" \
        --strip-debug --no-man-pages --no-header-files --compress=zip-6 \
        --output /jre \
    && /jre/bin/java -version


# ---------- 3. Infisical CLI (entrypoint isse prod secrets laata hai) ----------
# Alag stage me install, runtime me sirf binary jaati hai (apk repo / keys nahi).
FROM alpine:3.21 AS infisical
RUN wget -qO- https://artifacts-cli.infisical.com/setup.apk.sh | sh \
    && apk add --no-cache infisical \
    && cp "$(command -v infisical)" /infisical \
    && /infisical --version


# ---------- 4. Runner: Alpine + jlink runtime + JAR ----------
FROM alpine:3.21 AS runner

# zlib / libgcc: Java runtime ko musl pe chahiye. ca-certificates Alpine me pehle se (Infisical HTTPS ke liye).
RUN apk add --no-cache zlib libgcc \
    && addgroup -S app && adduser -S -G app app

ENV JAVA_HOME=/opt/java
ENV PATH="${JAVA_HOME}/bin:${PATH}"

COPY --from=jre /jre /opt/java
COPY --from=infisical /infisical /usr/local/bin/infisical

WORKDIR /app

# OpenTelemetry Java agent (traces/metrics, code badle bina). ADD --chmod: alag chmod layer
# me file dobara copy nahi hoti (pehle chmod ki wajah se agent image me do baar tha).
ADD --chmod=644 https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/latest/download/opentelemetry-javaagent.jar /app/opentelemetry-javaagent.jar

# Builder stage se SIRF JAR (source code nahi)
COPY --from=builder /app/app.jar app.jar
COPY --chmod=755 coreEngine/entrypoint.sh /app/entrypoint.sh

USER app

EXPOSE 9090

# Health check: /actuator/health (Spring Security me sabke liye khula hai).
# curl ki jagah busybox wget (Alpine me pehle se hai), taaki curl install na karna pade.
HEALTHCHECK --interval=30s --timeout=10s --retries=3 --start-period=40s \
  CMD wget -qO /dev/null http://localhost:9090/actuator/health || exit 1

# Infisical creds hon to secrets lao, phir JAR chalao
ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["java", "-javaagent:/app/opentelemetry-javaagent.jar", "-jar", "app.jar"]
