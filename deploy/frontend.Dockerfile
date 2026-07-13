# syntax=docker/dockerfile:1.7

FROM node:24.16.0-alpine AS build
WORKDIR /workspace

COPY web/package.json web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci

COPY web/ ./
RUN npm run build

FROM nginx:1.30.0-alpine
LABEL org.opencontainers.image.title="智维云 AgentOps Frontend"
LABEL org.opencontainers.image.description="Vue and Nginx frontend for the AgentOps service desk"

COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/dist/ /usr/share/nginx/html/

EXPOSE 80
