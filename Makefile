SHELL := /bin/bash

# TerraBlock is three Gradle modules, so every target names the module it acts on.
#   client -> client/build/install/client/bin/client   (Jaylib window)
#   server -> server/build/install/server/bin/server   (headless)
CLIENT_MAIN := terrablock.client.MainKt
SERVER_MAIN := terrablock.server.Main

CLIENT_DIST := client/build/install/client
SERVER_DIST := server/build/install/server
CLIENT_BIN  := $(CLIENT_DIST)/bin/client
SERVER_BIN  := $(SERVER_DIST)/bin/server

NATIVE_DIR := build/native
APP        := TerraBlock
ASSETS_SRC := client/src/main/resources/assets
VERSION    := 0.4.1

CONFIG_DIR        := native-image-config
SERVER_CONFIG_DIR := native-image-config-server

# Windows: Launch4j wraps the client fat jar in a single .exe.
# `launch4jc` is the command line tool that ships with Launch4j. The Linux
# download is a shell script with Windows line endings, so the recipe runs
# launch4j.jar with java when it finds a script instead of a binary.
LAUNCH4J     ?= launch4jc
WINDOWS_EXE  := dist/$(APP).exe
WINDOWS_CFG  := build/launch4j.xml
LAUNCH4J_TPL := packaging/launch4j.xml.in

# javaCPP builds the structs Raylib returns by value (Texture, Vector2, ...) with
# Unsafe.allocateInstance, which a native image refuses for unregistered types, so
# every sprite load throws and the client silently falls back to drawn shapes.
# This file is generated from the jaylib jar, so newly used structs are covered.
RAYLIB_CFG_DIR := native-image
# Native Image only reads files named reflect-config.json from a configuration
# directory, and merges every directory it is given.
RAYLIB_CFG     := $(RAYLIB_CFG_DIR)/reflect-config.json

# IncludeResources embeds the sprites and the generated assets/index.txt in the
# executable; without it a native build has no assets at all.
NATIVE_FLAGS        := --no-fallback -O1 -H:ConfigurationFileDirectories=$(CONFIG_DIR),$(RAYLIB_CFG_DIR) \
                       -H:IncludeResources=assets/.*
DEBUG_FLAGS         := --no-fallback -O0 -H:ConfigurationFileDirectories=$(CONFIG_DIR),$(RAYLIB_CFG_DIR) \
                       -H:IncludeResources=assets/.*
SERVER_NATIVE_FLAGS := --no-fallback -O1

.PHONY: help install install-client install-server run run-server jar windows \
        agent-config agent-config-server prepare release server-release \
        tiny-release small-release debug report clean

all: run

help:
	@echo "Targets:"
	@echo "  run                  Run the client with Gradle"
	@echo "  run-server           Run the server with Gradle"
	@echo "  jar                  Build both single-file jars"
	@echo "  windows              Wrap the client jar in dist/TerraBlock.exe (Launch4j)"
	@echo "  install              Build both application distributions"
	@echo "  agent-config         Generate Native Image config for the client"
	@echo "  agent-config-server  Generate Native Image config for the server"
	@echo "  release              Build the native client executable"
	@echo "  server-release       Build the native server executable"
	@echo "  tiny-release         Build and compress the client with UPX"
	@echo "  debug                Build an unoptimized native client"
	@echo "  report               Build the client with a Native Image report"
	@echo "  clean                Clean build artifacts"

install: install-client install-server

install-client:
	@./gradlew :client:installDist

install-server:
	@./gradlew :server:installDist

run:
	@./gradlew :client:run

run-server:
	@./gradlew :server:run

jar:
	@./gradlew :client:fatJar :server:fatJar
	@echo "client: $(CURDIR)/client/build/libs/$(APP)-client-$(VERSION).jar"
	@echo "server: $(CURDIR)/server/build/libs/$(APP)-server-$(VERSION).jar"

# Windows executable: the client jar is wrapped, so the exe carries the whole game
# and only needs a Java 17 runtime on the machine.
windows: jar
	@test -f packaging/TerraBlock.ico || { echo "packaging/TerraBlock.ico is missing."; exit 1; }
	@mkdir -p dist build
	@sed -e 's|@JAR@|$(CURDIR)/client/build/libs/$(APP)-client-$(VERSION).jar|g' \
	     -e 's|@OUT@|$(CURDIR)/$(WINDOWS_EXE)|g' \
	     -e 's|@ICON@|$(CURDIR)/packaging/TerraBlock.ico|g' \
	     -e 's|@VERSION@|$(VERSION)|g' $(LAUNCH4J_TPL) > $(WINDOWS_CFG)
	@set -e; L4J=$$(command -v $(LAUNCH4J) || true); \
	if [ -n "$$L4J" ]; then REAL=$$(readlink -f "$$L4J" 2>/dev/null || echo "$$L4J"); else REAL=; fi; \
	JAR=$$(dirname "$${REAL:-/nonexistent}")/launch4j.jar; \
	if [ -f "$$JAR" ]; then \
	  echo "launch4j: java -jar $$JAR"; \
	  java -Djava.awt.headless=true -jar "$$JAR" $(WINDOWS_CFG); \
	elif [ -n "$$L4J" ]; then \
	  echo "launch4j: $$L4J"; \
	  "$$L4J" $(WINDOWS_CFG); \
	else \
	  echo "Launch4j is required ($(LAUNCH4J) not on PATH)."; exit 1; \
	fi
	@echo "built $(WINDOWS_EXE)"

prepare: install-client
	@mkdir -p $(NATIVE_DIR)
	@rm -rf $(NATIVE_DIR)/assets
	@cp -r $(ASSETS_SRC) $(NATIVE_DIR)/assets

agent-config: install-client
	@rm -rf $(CONFIG_DIR)
	@mkdir -p $(CONFIG_DIR)
	@echo "Close the game window after it starts to finish metadata generation."
	@JAVA_TOOL_OPTIONS="-agentlib:native-image-agent=config-output-dir=$(CURDIR)/$(CONFIG_DIR)" ./$(CLIENT_BIN)

# The server stops itself as soon as it reads "stop" from stdin, which makes the
# agent run non-interactive and still exits normally so the config gets written.
agent-config-server: install-server
	@rm -rf $(SERVER_CONFIG_DIR)
	@mkdir -p $(SERVER_CONFIG_DIR)
	@echo "Collecting Native Image metadata from a short server run..."
	@echo "stop" | JAVA_TOOL_OPTIONS="-agentlib:native-image-agent=config-output-dir=$(CURDIR)/$(SERVER_CONFIG_DIR)" ./$(SERVER_BIN) 424242 22120

$(RAYLIB_CFG): install-client
	@mkdir -p $(RAYLIB_CFG_DIR)
	@set -e; JAYLIB=$$(ls $(CLIENT_DIST)/lib/jaylib-*.jar | head -1); \
	{ echo '['; \
	  unzip -Z1 "$$JAYLIB" 'com/raylib/Raylib$$*.class' \
	    | sed -e 's|^com/raylib/||' -e 's|\.class$$||' \
	    | sed -e 's|^|  {"name":"com.raylib.|' -e 's|$$|","allDeclaredFields":true,"unsafeAllocated":true}|' \
	    | paste -sd, - ; \
	  echo ']'; } > $@
	@echo "registered $$(grep -o 'unsafeAllocated' $@ | wc -l) raylib types for the native image"

release: prepare $(RAYLIB_CFG)
	@test -f $(CONFIG_DIR)/reflect-config.json || { echo "Run 'make agent-config' first."; exit 1; }
	@command -v native-image >/dev/null || { echo "native-image (GraalVM JDK) is required."; exit 1; }
	@set -e; JARS=($(CLIENT_DIST)/lib/*.jar); CP=$$(IFS=:; echo "$${JARS[*]}"); \
	native-image $(NATIVE_FLAGS) -cp "$$CP" $(CLIENT_MAIN) $(NATIVE_DIR)/$(APP)
	@echo "built $(NATIVE_DIR)/$(APP)"

server-release: install-server
	@command -v native-image >/dev/null || { echo "native-image (GraalVM JDK) is required."; exit 1; }
	@mkdir -p $(NATIVE_DIR)
	@set -e; JARS=($(SERVER_DIST)/lib/*.jar); CP=$$(IFS=:; echo "$${JARS[*]}"); \
	native-image $(SERVER_NATIVE_FLAGS) -cp "$$CP" $(SERVER_MAIN) $(NATIVE_DIR)/$(APP)-server
	@echo "built $(NATIVE_DIR)/$(APP)-server"

tiny-release: release
	@command -v upx >/dev/null || { echo "UPX is required."; exit 1; }
	@cp $(NATIVE_DIR)/$(APP) $(NATIVE_DIR)/$(APP)-tiny
	@upx --best --ultra-brute $(NATIVE_DIR)/*

small-release: release
	@command -v upx >/dev/null || { echo "UPX is required."; exit 1; }
	@cp $(NATIVE_DIR)/$(APP) $(NATIVE_DIR)/$(APP)-tiny
	@upx --best $(NATIVE_DIR)/*

debug: prepare $(RAYLIB_CFG)
	@test -f $(CONFIG_DIR)/reflect-config.json || { echo "Run 'make agent-config' first."; exit 1; }
	@command -v native-image >/dev/null || { echo "native-image (GraalVM JDK) is required."; exit 1; }
	@set -e; JARS=($(CLIENT_DIST)/lib/*.jar); CP=$$(IFS=:; echo "$${JARS[*]}"); \
	native-image $(DEBUG_FLAGS) -cp "$$CP" $(CLIENT_MAIN) $(NATIVE_DIR)/$(APP)-debug

report: prepare $(RAYLIB_CFG)
	@test -f $(CONFIG_DIR)/reflect-config.json || { echo "Run 'make agent-config' first."; exit 1; }
	@command -v native-image >/dev/null || { echo "native-image (GraalVM JDK) is required."; exit 1; }
	@set -e; JARS=($(CLIENT_DIST)/lib/*.jar); CP=$$(IFS=:; echo "$${JARS[*]}"); \
	native-image $(NATIVE_FLAGS) -H:+BuildReport -cp "$$CP" $(CLIENT_MAIN) $(NATIVE_DIR)/$(APP)-report

clean:
	@./gradlew clean
	@rm -rf $(NATIVE_DIR) $(CONFIG_DIR) $(SERVER_CONFIG_DIR)
