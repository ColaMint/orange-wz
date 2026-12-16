.DEFAULT_GOAL := help
.PHONY: help dev dev-frontend dev-backend build windows mac package run clean

PYTHON ?= python3

help:
	@echo "make dev          同时启动前端和后端"
	@echo "make dev-backend  仅启动后端"
	@echo "make dev-frontend 仅启动前端"
	@echo "make build        构建前端并生成加密 JAR"
	@echo "make windows      构建 Windows x64 发行包"
	@echo "make mac          构建 macOS Apple Silicon 发行包"
	@echo "make package      构建上述两个发行包（JAR 只构建一次）"
	@echo "make run          运行已构建的 JAR"
	@echo "make clean        清理构建产物（保留项目外的 JRE 缓存）"

dev:
	$(MAKE) -j2 dev-backend dev-frontend

dev-backend:
	./mvnw spring-boot:run -Dspring-boot.run.jvmArguments="-Xmx8g"

dev-frontend:
	cd vue && yarn dev

build:
	cd vue && yarn install && yarn build-only
	./mvnw clean package -DskipTests

windows: build
	$(PYTHON) scripts/package.py windows

mac: build
	$(PYTHON) scripts/package.py mac

package: windows mac

run:
	java -javaagent:target/OrzRepacker.jar -jar target/OrzRepacker.jar

clean:
	./mvnw clean
	rm -rf vue/dist
