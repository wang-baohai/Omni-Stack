FROM node:22-bookworm

RUN apt-get update \
    && apt-get install -y --no-install-recommends chromium \
    && rm -rf /var/lib/apt/lists/*

RUN mkdir -p /opt/grafana-shot \
    && cd /opt/grafana-shot \
    && npm init -y >/dev/null \
    && npm install puppeteer-core --registry=https://registry.npmmirror.com --silent

ENV NODE_PATH=/opt/grafana-shot/node_modules
ENV PUPPETEER_EXECUTABLE_PATH=/usr/bin/chromium

ENTRYPOINT ["node"]
