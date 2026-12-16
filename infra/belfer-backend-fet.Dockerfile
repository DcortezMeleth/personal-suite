# The belFER backend, with FET inside it.
#
# FET is a separate program rather than a library, and the backend has to be
# able to run it. Of the ways to arrange that, this is the dull one: no Docker
# socket mounted into the service (which is root on the host by another name),
# no sidecar with a protocol of its own to invent and debug, no shared volume
# whose path has to mean the same thing on both sides of a mount. The command
# is `fet-cl`, the way it would be on a machine with the package installed,
# and belfer.fet.command says exactly that.
#
# Assembled rather than built: the app comes from the image Bazel builds,
# which has no RUN step, and FET's runtime needs a package manager. So the
# order is
#
#   bazel run //services/belFER/backend:server_image_load
#   docker compose build belfer-backend
#
# and compose knows the second depends on the first having happened.
#
# FET is compiled from upstream source, pinned by version and checksum, with
# exactly the recipe in services/belFER/fet/Dockerfile — the image a laptop
# runs — so that a laptop and the home lab run the same engine. Keep the two
# in step: same FET_VERSION, same FET_SHA256, same build lines. Ubuntu's own
# package is 6.8.5, which cannot say "begins or ends the students' day", and
# the exporter now does (docs/RULES.md G1).
#
# The build stage is Ubuntu Noble, the same archive eclipse-temurin:25-jre-noble
# draws from, so the binary links against the QtCore the final image installs.
# Under compose it builds for linux/amd64 like everything else here; on an
# arm64 laptop that compile runs emulated and takes a while, once.
# Pinned by digest, not only by tag. ubuntu:24.04 is re-published every few
# weeks, and a new digest under the same tag throws away the build cache:
# the home lab then recompiled FET, about ten minutes, on a deploy that
# changed nothing in it (2026-12-16). To move to a newer Noble, replace the
# digest with the one `docker buildx imagetools inspect ubuntu:24.04` shows,
# in services/belFER/fet/Dockerfile and infra/belfer-backend-fet.Dockerfile
# together.
FROM ubuntu:24.04@sha256:b70dd3c4c01054b2d52f59986b17a9b070612a0a8eee1bc8a8dde885bd120e18 AS fet

ARG FET_VERSION=7.12.1
ARG FET_SHA256=6a4305d5dda5efecde920fafc7c6b51d80ce47966b9e8e60bb76078da0bd4246

RUN apt-get update \
 && apt-get install --no-install-recommends -y \
      build-essential ca-certificates curl xz-utils qt6-base-dev qmake6 \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /src
# FET moves a release to download/old/ once a newer one is out, so the pinned
# version is looked for in both places; the checksum below decides either way.
RUN (curl -fsSL -o fet.tar.xz "https://lalescu.ro/liviu/fet/download/fet-${FET_VERSION}.tar.xz" \
     || curl -fsSL -o fet.tar.xz "https://lalescu.ro/liviu/fet/download/old/fet-${FET_VERSION}.tar.xz") \
 && echo "${FET_SHA256}  fet.tar.xz" | sha256sum -c - \
 && tar -xJf fet.tar.xz

WORKDIR /src/fet-${FET_VERSION}/src
RUN qmake6 src-cl.pro \
 && make -j"$(nproc)" \
 && strip ../fet-cl \
 && cp ../fet-cl /fet-cl

# Everything the app runs on, apart from the app: Java, QtCore and FET. It
# depends on nothing that changes between deploys, so Docker builds it once
# and keeps it. It used to be laid on top of the Bazel image instead, which is
# new on every deploy, so QtCore was downloaded and installed again each time
# (1.5 minutes on the home lab, 2026-12-16).
#
# The base is the image Bazel builds the app on, pinned to the same digest
# (MODULE.bazel, temurin_jre): the app's launcher runs /opt/java/openjdk
# (platforms/BUILD.bazel), so it must find the same Java here. Change the
# digest in both places together.
FROM eclipse-temurin@sha256:334f294a3edd3fc7c2a7b12ed0f4b3f43c2e9bd39de2867996b4ae6a652721bf AS runtime

RUN apt-get update \
 && apt-get install --no-install-recommends -y libqt6core6t64 \
 && rm -rf /var/lib/apt/lists/*
COPY --from=fet /fet-cl /usr/bin/fet-cl

FROM belfer-backend:local AS app

# The app's files from the Bazel image, and the settings that image starts
# them with (services/belFER/backend/BUILD.bazel, oci_image server_image;
# keep the two in step). JAVA_RUNFILES builds the classpath, TEST_SRCDIR
# finds the launcher's wrapper; both are explained there.
FROM runtime
COPY --from=app /app /app
ENV JAVA_RUNFILES=/app/server.jar.runfiles
ENV TEST_SRCDIR=/app/server.jar.runfiles
EXPOSE 8081
ENTRYPOINT ["/app/server"]

# Somewhere writable for the file FET is given and the directory it answers
# in. Not the default under $HOME: a container's home is an accident of the
# base image, and this should not change if that does.
ENV BELFER_FET_WORK_ROOT=/var/tmp/belfer-fet
ENV BELFER_FET_COMMAND="fet-cl --inputfile={dir}/school.fet --outputdir={dir}/out"
