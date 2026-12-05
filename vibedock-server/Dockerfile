# MANUAL=skip leaves out the manual (PDF and its screenshots), for quick local builds; the administration then shows no
# manual link.
ARG MANUAL=full
# The version comes from the Git tag of the sources (scripts/version.sh). Compose and scripts/image.sh pass the
# repository's .git as the build context "git"; a plain "docker build" gets this empty stage and builds 0.0.0-SNAPSHOT.
FROM scratch AS git
# The HTML design of the manual and its fonts come from the working tree as build contexts "htmlstyle" and "fonts"
# (compose.yaml), so they need no commit; without the contexts these stages are empty and the manual cannot be made.
FROM scratch AS htmlstyle
FROM scratch AS fonts
FROM --platform=$BUILDPLATFORM alpine:3.24 AS version
RUN apk add --no-cache git
RUN --mount=type=bind,from=git,target=/repo.git --mount=type=bind,target=/w/vibedock-server \
    GIT_DIR=/repo.git GIT_WORK_TREE=/w sh /w/vibedock-server/scripts/version.sh > /version && cat /version

# The Twemoji graphics versioned in the repository (third-party/twemoji, graphics CC BY 4.0; origin and checksum in
# its README.md), passed as the build context "twemoji" (compose.yaml, scripts/image.sh, the release workflow). The
# same files serve the tests, the manual and the server. Without that context this stage stops the build.
FROM --platform=$BUILDPLATFORM alpine:3.24 AS twemoji
RUN echo "The Twemoji graphics are missing: build with --build-context twemoji=../third-party/twemoji (see compose.yaml)" >&2 && exit 1

# The JAR does not depend on the target platform: built natively, also when building for another one.
FROM --platform=$BUILDPLATFORM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline
# Where the server and the tests look for them from /build (Twemoji.locate): ../third-party/twemoji/svg.
COPY --from=twemoji / /third-party/twemoji
# The usage API contract; a test checks real answers against it.
COPY usage.schema.json ./
# The theme tests read the schemas and the example package from themes/ (the server itself does not).
COPY themes ./themes
COPY src ./src
COPY --from=version /version /version
RUN mvn -B verify -Drevision="$(cat /version)"

# The converter of the Doom firmware's game data (doom/README.md), built for the target platform and linked so that it runs in
# the runtime image.
FROM gcc:15-bookworm AS whd-gen
WORKDIR /w
COPY doom/whd-gen ./
RUN make

FROM --platform=$BUILDPLATFORM node:26-bookworm-slim AS node

FROM node:26-bookworm-slim AS login-clients
RUN npm install -g @openai/codex@0.164.0 @anthropic-ai/claude-code@2.1.310 @xai-official/grok@1.0.70 @google/gemini-cli@0.65.0 esptool-js@0.7.0

# The runtime without the application: everything installed that carries a license, and the inventory of it
# (/app/legal/components.json). Before the manual, so that the PDF lists the same components as the administration.
FROM eclipse-temurin:27-jre AS runtime
RUN apt-get update && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core libatomic1 && rm -rf /var/lib/apt/lists/*
COPY --from=login-clients /usr/local/bin/node /usr/local/bin/node
COPY --from=login-clients /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s /usr/local/lib/node_modules/@openai/codex/bin/codex.js /usr/local/bin/codex \
    && ln -s /usr/local/lib/node_modules/@anthropic-ai/claude-code/bin/claude.exe /usr/local/bin/claude \
    && ln -s /usr/local/lib/node_modules/@xai-official/grok/bin/grok-native /usr/local/bin/grok \
    && ln -s /usr/local/lib/node_modules/@google/gemini-cli/bundle/gemini.js /usr/local/bin/gemini \
    && mkdir -p /app /data && chown -R 10001:10001 /app /data
COPY --from=twemoji / /app/twemoji
# The fonts of the manual (third-party/fonts): only their licenses are listed by the inventory below.
COPY --from=fonts / /app/fonts
COPY scripts/license-inventory.mjs /app/license-inventory.mjs
RUN node /app/license-inventory.mjs

# The user manual (docs/manual) as PDF, linked in the administration's footer: the screenshots are taken again from
# these sources with the demo data (scripts/docs.sh), then pandoc makes the PDF, ending with the
# licenses of the runtime stage's inventory. The text comes from the "git" context; without it the image has no
# manual. Built natively, also when building for another platform.
FROM build AS manual-full
# The manual is made in the HTML design (docs/manual/style-html, fonts in third-party/fonts, both from the build contexts
# htmlstyle and fonts): pandoc 3 makes HTML, the Chromium of the screenshots prints it.
RUN apt-get update && apt-get install -y --no-install-recommends git pandoc fonts-dejavu-core libatomic1 && rm -rf /var/lib/apt/lists/* \
    && git config --global safe.directory '*'
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm && ln -s ../lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx
ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright
COPY e2e/package.json e2e/package-lock.json ./e2e/
RUN cd e2e && npm ci --silent && npx playwright install --with-deps chromium
COPY scripts ./scripts
COPY e2e/docs ./e2e/docs
COPY e2e/vendor ./e2e/vendor
COPY --from=runtime /app/legal/components.json /legal/components.json
COPY --from=htmlstyle / /docs/manual/style-html
COPY --from=fonts / /third-party/fonts
RUN --mount=type=bind,from=git,target=/repo.git mkdir -p /out && if git --git-dir=/repo.git rev-parse -q --verify HEAD >/dev/null; then \
      git --git-dir=/repo.git archive HEAD docs/manual docs/development docs/design docs/reference docs/logo.svg | tar -x -C / \
      && env DOCS_PDF=/out/vibedock-manual.pdf DOCS_COMMIT=$(git --git-dir=/repo.git rev-parse HEAD) DOCS_STAMP=$(git --git-dir=/repo.git show -s --format=%ct HEAD) \
         DOCS_VERSION="$(cat /version)" LICENSE_INVENTORY=/legal/components.json sh scripts/docs.sh; \
    fi

FROM alpine:3.24 AS manual-skip
RUN mkdir /out

# The project documents (README, AGENTS, protocol, ...) with their pictures as committed, shown by the administration
# (/readme.html). Independent of MANUAL: only the "git" context is needed; without it the image has none and the
# footer links GitHub.
FROM alpine:3.24 AS readme
RUN apk add --no-cache git tar && git config --global safe.directory '*'
RUN --mount=type=bind,from=git,target=/repo.git mkdir -p /out/readme && if git --git-dir=/repo.git rev-parse -q --verify HEAD >/dev/null; then \
      git --git-dir=/repo.git archive HEAD README.md AGENTS.md CHANGELOG.md SECURITY.md LICENSE NOTICE vibedock-server/README.md vibedock-server/DEPENDENCIES.md vibedock-client/README.md vibedock-client/FLASHING.md vibedock-client/TLS.md vibedock-client/DEPENDENCIES.md docs/manual docs/development docs/design docs/reference docs/logo.svg | tar -x -C /out/readme; \
    fi

FROM manual-${MANUAL} AS manual

FROM runtime
WORKDIR /app
COPY --from=build --chown=10001:10001 /build/target/vibedock-server.jar /app/app.jar
COPY --from=manual /out /app/manual
COPY --from=readme /out/readme /app/manual/readme
# No display firmware in the image: the server downloads it from the client releases (firmware-sources.yaml) into the
# data directory. Only the browser flasher's library lives here.
COPY --from=login-clients /usr/local/lib/node_modules/esptool-js/bundle.js /app/firmware/esptool.js
COPY --from=whd-gen --chmod=755 /w/whd_gen /app/doom/whd_gen
COPY --chmod=755 docker-entrypoint.sh login-provider.sh /app/
USER 10001:10001
ENV DATA_DIR=/data ADMIN_BIND_ADDRESS=0.0.0.0 HOME=/dev/shm/vibedock-home CODEX_HOME=/dev/shm/vibedock-home/codex CLAUDE_CONFIG_DIR=/dev/shm/vibedock-home/claude
EXPOSE 10002 10001
ENTRYPOINT ["/app/docker-entrypoint.sh"]
