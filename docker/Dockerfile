# syntax=docker/dockerfile:1
# Match Angular's supported Node version.
FROM node:24.19.0-bullseye AS node
FROM maven:3.9.11-eclipse-temurin-25 AS build
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm
WORKDIR /workspace
COPY sdnnt/src/main/ui/package*.json sdnnt/src/main/ui/
RUN --mount=type=cache,target=/root/.npm cd sdnnt/src/main/ui && npm install
COPY pom.xml ./
COPY openapi/ openapi/
COPY sdnnt/ sdnnt/
# Only HEAD and refs are included; .dockerignore excludes Git objects.
COPY .git/ .git/
# Windows checkouts may contain CRLF, while Spotless runs in this Linux stage.
RUN find openapi sdnnt -type f -name '*.java' -exec sed -i 's/\r$//' {} +
RUN --mount=type=cache,target=/root/.m2 \
    mkdir -p .git/objects && \
    revision="$(git rev-parse HEAD)" && \
    printf '{"git.commit.id":"%s","git.commit.id.abbrev":"%.7s"}\n' "$revision" "$revision" \
      > sdnnt/src/main/resources/git.properties && \
    mvn -B -DskipGitRevision=true clean install --file pom.xml

FROM tomcat:9.0-jdk25-temurin
ENV JAVA_OPTS="-Duser.home=/opt/app-root/src -Dfile.encoding=UTF-8"
ENV CATALINA_OPTS="-Dsdnnt.maintenance.port=8081"
RUN sed -i '/<Service name="Catalina">/a\    <Connector address="127.0.0.1" port="8081" protocol="HTTP/1.1" />' "$CATALINA_HOME/conf/server.xml" \
    && grep -Fq 'address="127.0.0.1" port="8081"' "$CATALINA_HOME/conf/server.xml"
RUN groupadd -g 8983 sdnnt && useradd -u 8983 -g sdnnt -m -d /opt/app-root/src sdnnt \
    && mkdir -p /opt/app-root/src/.sdnnt /opt/app-root/src/bin \
    && chown -R sdnnt:sdnnt /usr/local/tomcat /opt/app-root/src
COPY --from=build --chown=sdnnt:sdnnt /workspace/sdnnt/target/sdnnt-*.war /usr/local/tomcat/webapps/sdnnt.war
USER 8983
EXPOSE 8080
CMD ["catalina.sh", "run"]
