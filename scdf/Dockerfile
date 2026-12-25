# Spring Cloud Data Flow 2.11.5 local server image extended with a Java 21 runtime
# for launching Boot 3 / Spring Batch 5 task apps (--bootVersion 3).
#
# The upstream 2.11.5 image ships with Java 11 (enough for the SCDF server itself, not
# for Boot 3 task apps). We keep SCDF on its bundled JRE and copy Temurin 21 next to it;
# the local task platform account "default" is pointed at the Java 21 binary.

FROM eclipse-temurin:21-jre AS jre21

FROM springcloud/spring-cloud-dataflow-server:2.11.5
COPY --from=jre21 /opt/java/openjdk /opt/java/openjdk21
ENV SPRING_APPLICATION_JSON='{"spring.cloud.dataflow.task.platform.local.accounts.default":{"javaCmd":"/opt/java/openjdk21/bin/java","javaOpts":"-Xmx512m"}}'
