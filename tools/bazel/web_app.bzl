"""A suite frontend: type check, Vite build, and nginx images for amd64 and arm64.

    load("@npm//services/belFER/frontend:vite/package_json.bzl", vite_bin = "bin")

    web_app(
        app = "belFER",
        vite = vite_bin.vite,
        backend_port = 8081,
    )

defines, in the calling package:

    :node_modules                    the package's npm dependencies, linked
    :app_ts                          the type check (no output; see below)
    :build                           the Vite bundle in dist/
    :unit_test                       src/**/*.test.ts[x] under Vitest, if `vitest` is given
    :frontend_image[_arm64]          the bundle behind nginx, linux/amd64 or arm64
    :frontend_image_load[_arm64]     loads it as <app>-frontend:local[-arm64]

`vite` (and `vitest`) are passed in because rules_js generates one binary per
package that depends on it, and a macro cannot load a file whose path depends
on its caller.
"""

load("@aspect_rules_js//js:defs.bzl", "js_library")
load("@aspect_rules_ts//ts:defs.bzl", "ts_config", "ts_project")
load("@npm//:defs.bzl", "npm_link_all_packages")
load("@rules_oci//oci:defs.bzl", "oci_image", "oci_load")
load("@rules_pkg//pkg:tar.bzl", "pkg_tar")

# What every app's screens are built from; anything more goes in `ts_deps`.
TS_DEPS = [
    ":node_modules/@delfin/ui",
    ":node_modules/@types/react",
    ":node_modules/@types/react-dom",
    ":node_modules/react",
    ":node_modules/react-dom",
    ":node_modules/react-router-dom",
]

def web_app(
        app,
        vite,
        backend_port,
        ts_deps = [],
        vitest = None,
        test_deps = [],
        backend_url = None,
        upload_limit = "20m",
        proxy_timeout = "60s"):
    """Defines an app's frontend targets in the calling package.

    Args:
      app: the app's name as written, e.g. "belFER".
      vite: the package's `vite_bin.vite`.
      backend_port: the port the app's backend listens on.
      ts_deps: npm packages the screens use beyond TS_DEPS.
      vitest: the package's `vitest_bin.vitest_test`, when it has tests.
      test_deps: npm packages only the tests use, Vitest included.
      backend_url: where nginx finds the backend; by default the compose
        service http://<app>-backend:<backend_port>.
      upload_limit: nginx's client_max_body_size for /api.
      proxy_timeout: nginx's read and send timeouts for /api.
    """
    key = app.lower()

    npm_link_all_packages(name = "node_modules")

    ts_config(
        name = "tsconfig",
        src = "tsconfig.json",
        deps = ["//:tsconfig_base"],
    )

    # tsconfig.base.json sets noEmit: true, so this is a pure type check,
    # producing no .js or .d.ts. Vite (below) transpiles the actual JS
    # straight from the sources.
    #
    # declaration/declaration_map/source_map look redundant beside no_emit,
    # but rules_ts validates that these attributes mirror tsconfig.base.json
    # and fails the build when they drift, so they stay.
    ts_project(
        name = "app_ts",
        srcs = native.glob(["src/**/*.ts", "src/**/*.tsx"]),
        tsconfig = ":tsconfig",
        deps = TS_DEPS + ts_deps + test_deps,
        declaration = True,
        declaration_map = True,
        source_map = True,
        resolve_json_module = True,
        no_emit = True,
        visibility = ["//visibility:private"],
    )

    # With no_emit, rules_ts puts the type check in an output group rather
    # than the target's default outputs, so :app_ts alone builds nothing, and
    # Bazel never runs an action that produces nothing: the check reported
    # success on every build while never once running.
    #
    # Naming the group turns it into a real file, and listing it in the Vite
    # build makes a type error fail the build that matters. rules_ts's own
    # :app_ts_typecheck_test, which `bazel test //...` picks up, only guards
    # the test command.
    native.filegroup(
        name = "app_typecheck",
        srcs = [":app_ts"],
        output_group = "typecheck",
        visibility = ["//visibility:private"],
    )

    vite(
        name = "build",
        args = ["build"],
        chdir = native.package_name(),
        srcs = [
            ":app_ts",
            ":app_typecheck",
            "index.html",
            "package.json",
            "postcss.config.js",
            "vite.config.ts",
            ":node_modules/vite",
            ":node_modules/@vitejs/plugin-react",
            ":node_modules/@tailwindcss/postcss",
            ":node_modules/tailwindcss",
            "//libs/ui:ui",
        ] + native.glob(["src/**"]) + native.glob(["public/**"], allow_empty = True),
        out_dirs = ["dist"],
        # Rolldown, Vite 8's bundler, is native code and resolves the
        # sandbox's symlinks to their real paths, outside the project root,
        # where it refuses to write index.html. Unsandboxed, the inputs are
        # the files themselves.
        execution_requirements = {"no-sandbox": "1"},
        visibility = ["//visibility:public"],
    )

    if vitest:
        # Apart from the test because its tag would also land on the actions
        # copying these files, which :app_ts and :build share.
        js_library(
            name = "unit_test_srcs",
            srcs = ["package.json", "postcss.config.js", "vite.config.ts"] + native.glob(["src/**"]),
            visibility = ["//visibility:private"],
        )

        vitest(
            name = "unit_test",
            size = "small",
            args = ["run"],
            chdir = native.package_name(),
            data = [
                ":unit_test_srcs",
                ":node_modules/vite",
                ":node_modules/@vitejs/plugin-react",
                # For libs/ui's stylesheets. The test runs unsandboxed, so it
                # finds postcss.config.js whenever :build has copied it, and
                # fails if the plugin it names is not there yet.
                ":node_modules/@tailwindcss/postcss",
                ":node_modules/tailwindcss",
                "//libs/ui:ui",
            ] + TS_DEPS + ts_deps + test_deps,
            # As for the build above: Vite follows the sandbox's symlinks to
            # their real paths, which the sandbox then does not let it read.
            tags = ["no-sandbox"],
        )

    pkg_tar(
        name = "dist_layer",
        srcs = [":build"],
        strip_prefix = "dist",
        package_dir = "/usr/share/nginx/html",
    )

    # Into /etc/nginx/templates rather than conf.d: the nginx image's
    # entrypoint runs envsubst over anything it finds there and writes the
    # result to conf.d.
    pkg_tar(
        name = "nginx_conf_layer",
        srcs = ["//infra/nginx:app.conf.template"],
        package_dir = "/etc/nginx/templates",
        remap_paths = {"/app.conf.template": "/default.conf.template"},
    )

    env = {
        "BACKEND_URL": backend_url or "http://%s-backend:%d" % (key, backend_port),
        "UPLOAD_LIMIT": upload_limit,
        "PROXY_TIMEOUT": proxy_timeout,
    }

    # The bundle is HTML and JavaScript, so the two images differ only in
    # their nginx base. No platform transition: it would rebuild the graph
    # for Linux, Vite included, and Vite is a host tool. amd64 is what the
    # home lab runs; arm64 starts the app on an Apple laptop.
    for suffix, base, tag in [
        ("", "@nginx_base", "local"),
        ("_arm64", "@nginx_base_linux_arm64_v8", "local-arm64"),
    ]:
        oci_image(
            name = "frontend_image" + suffix,
            base = base,
            tars = [":dist_layer", ":nginx_conf_layer"],
            exposed_ports = ["80"],
            env = env,
        )

        oci_load(
            name = "frontend_image_load" + suffix,
            image = ":frontend_image" + suffix,
            repo_tags = ["%s-frontend:%s" % (key, tag)],
        )
