"""A suite backend: library, server, linux/amd64 image, load target and tests.

    scala_service(
        app = "belFER",
        main_class = "bel.Main",
        port = 8081,
    )

defines, in the calling package:

    :lib                the app's code, with //libs/server and its migrations
    :server             the runnable server (`bazel run`)
    :server_image       an OCI image for linux/amd64 on the base image's JRE
    :server_image_load  loads it as <app>-backend:local
    :unit_test          everything under src/test/scala

Anything else a backend has (belFER's `solve` and `worker`) is written beside
the call and depends on `:lib`.
"""

load("@aspect_bazel_lib//lib:transitions.bzl", "platform_transition_filegroup")
load("@rules_oci//oci:defs.bzl", "oci_image", "oci_load")
load("@rules_pkg//pkg:tar.bzl", "pkg_tar")
load("@rules_scala//scala:scala.bzl", "scala_binary", "scala_library", "scala_test")

# Warnings we want to read rather than count.
#
# Scala's default rolls deprecations into a tally ("36 deprecation warnings;
# re-run with -deprecation"), and that is exactly how thirty-six calls to a
# method http4s had renamed sat unnoticed through several upgrades. -Wunused
# turned up twenty-three more pieces of dead code the same afternoon.
#
# All of it is at zero, which is the only state worth defending: one warning
# is a thing you fix, forty is a thing you scroll past.
SCALACOPTS = ["-deprecation", "-feature", "-Wunused:all"]

# rules_jvm_external does not place transitive dependencies on the scalac
# classpath, so every type visible during compilation has to be named
# (TECH_STACK.md). The list was arrived at the hard way, and is the same for
# every backend, so it lives here once.
SERVICE_DEPS = [
    "//libs/server",
    "@maven//:ch_qos_logback_logback_classic",
    "@maven//:co_fs2_fs2_core_3",
    "@maven//:co_fs2_fs2_io_3",
    "@maven//:com_comcast_ip4s_core_3",
    "@maven//:com_typesafe_config",
    "@maven//:io_circe_circe_core_3",
    "@maven//:io_circe_circe_generic_3",
    "@maven//:io_circe_circe_parser_3",
    "@maven//:org_flywaydb_flyway_core",
    "@maven//:org_flywaydb_flyway_database_postgresql",
    "@maven//:org_http4s_http4s_circe_3",
    "@maven//:org_http4s_http4s_client_3",
    "@maven//:org_http4s_http4s_core_3",
    "@maven//:org_http4s_http4s_dsl_3",
    "@maven//:org_http4s_http4s_ember_client_3",
    "@maven//:org_http4s_http4s_ember_server_3",
    "@maven//:org_http4s_http4s_server_3",
    "@maven//:org_postgresql_postgresql",
    "@maven//:org_tpolecat_doobie_core_3",
    "@maven//:org_tpolecat_doobie_free_3",
    "@maven//:org_tpolecat_doobie_hikari_3",
    "@maven//:org_tpolecat_doobie_postgres_3",
    "@maven//:org_tpolecat_typename_3",
    "@maven//:org_typelevel_case_insensitive_3",
    "@maven//:org_typelevel_cats_core_3",
    "@maven//:org_typelevel_cats_effect_3",
    "@maven//:org_typelevel_cats_effect_kernel_3",
    "@maven//:org_typelevel_cats_effect_std_3",
    "@maven//:org_typelevel_cats_free_3",
    "@maven//:org_typelevel_cats_kernel_3",
    "@maven//:org_typelevel_cats_mtl_3",
    "@maven//:org_typelevel_cats_parse_3",
    "@maven//:org_typelevel_keypool_3",
    "@maven//:org_typelevel_literally_3",
    "@maven//:org_typelevel_log4cats_core_3",
    "@maven//:org_typelevel_log4cats_slf4j_3",
    "@maven//:org_typelevel_vault_3",
]

def scala_service(
        app,
        main_class,
        port,
        deps = [],
        test_deps = [],
        test_resources = [],
        visibility = None):
    """Defines an app's backend targets in the calling package.

    Args:
      app: the app's name as written, e.g. "belFER". Its migrations are taken
        from //db/<app>:migrations and its image is tagged <app>-backend:local
        in lower case.
      main_class: the server's entry point.
      port: the port the server listens on inside its container.
      deps: dependencies beyond SERVICE_DEPS.
      test_deps: dependencies of the tests beyond :lib and SERVICE_DEPS.
      test_resources: files the tests read from the classpath.
      visibility: of :lib; private by default.
    """
    key = app.lower()

    scala_library(
        name = "lib",
        scalacopts = SCALACOPTS,
        srcs = native.glob(["src/main/scala/**/*.scala"]),
        # Resources keep their repo-relative path on the classpath, which is
        # where AppName.migrations points Flyway.
        resources = native.glob(["src/main/resources/**/*"], allow_empty = True) +
                    ["//db/%s:migrations" % app],
        deps = SERVICE_DEPS + deps,
        visibility = visibility or ["//visibility:private"],
    )

    scala_binary(
        name = "server",
        main_class = main_class,
        deps = [":lib"],
        visibility = ["//visibility:public"],
    )

    # Two workarounds below are not obvious and should not be "simplified"
    # away:
    #
    #  * platform_transition_filegroup cross-builds :server for linux/amd64.
    #    A host build would ship a macOS launcher set up for a macOS JDK.
    #    Built for //platforms:linux_amd64, the launcher instead runs the base
    #    image's own Temurin and the runfiles carry no JDK
    #    (platforms/BUILD.bazel). A global --platforms flag would drag the
    #    host-side tar and docker-load tooling onto the wrong platform too.
    #
    #  * The env block names the runfiles directory explicitly. pkg_tar's
    #    include_runfiles names it after the jar (server.jar.runfiles), not the
    #    launcher, so the launcher's self-detection looks in the wrong place.
    #    Both vars are needed: JAVA_RUNFILES builds the classpath and
    #    TEST_SRCDIR locates rules_scala's wrapper, which starts the JVM, and
    #    TEST_SRCDIR is only derived from JAVA_RUNFILES inside the auto-detect
    #    block that presetting JAVA_RUNFILES skips.
    #    infra/belfer-backend-fet.Dockerfile repeats this env and entrypoint,
    #    as it copies only /app from belFER's image.
    platform_transition_filegroup(
        name = "server_linux_amd64",
        srcs = [":server"],
        target_platform = "//platforms:linux_amd64",
    )

    pkg_tar(
        name = "server_layer",
        srcs = [":server_linux_amd64"],
        include_runfiles = True,
        package_dir = "/app",
    )

    oci_image(
        name = "server_image",
        base = "@temurin_jre",
        tars = [":server_layer"],
        entrypoint = ["/app/server"],
        env = {
            "JAVA_RUNFILES": "/app/server.jar.runfiles",
            "TEST_SRCDIR": "/app/server.jar.runfiles",
        },
        exposed_ports = [str(port)],
    )

    # `bazel build` alone gives a portable tarball, which the deploy script
    # copies to the home lab and loads there; `bazel run` loads it locally.
    oci_load(
        name = "server_image_load",
        image = ":server_image",
        repo_tags = ["%s-backend:local" % key],
    )

    scala_test(
        name = "unit_test",
        scalacopts = SCALACOPTS,
        srcs = native.glob(["src/test/scala/**/*.scala"]),
        resources = test_resources,
        deps = [":lib"] + SERVICE_DEPS + test_deps,
    )
