FROM node:24-alpine AS test
WORKDIR /app
COPY package*.json .
RUN --mount=type=cache,id=stockflow-npm,target=/root/.npm npm ci
COPY . .
CMD ["sh","-ec","npm ci && npm run lint && npm run typecheck && npm test && npm run build"]
FROM test AS build
RUN npm run build
FROM nginx:1.28-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
