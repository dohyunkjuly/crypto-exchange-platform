FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .

# Inlined at build time, so the URL is the one the browser uses: http://localhost:8083, not http://admin-bff:8083.
ARG NEXT_PUBLIC_ADMIN_BFF_URL
ENV NEXT_PUBLIC_ADMIN_BFF_URL=$NEXT_PUBLIC_ADMIN_BFF_URL
ARG NEXT_PUBLIC_EXCHANGE_NAME
ENV NEXT_PUBLIC_EXCHANGE_NAME=$NEXT_PUBLIC_EXCHANGE_NAME
RUN npm run build
RUN mkdir -p public

FROM node:22-alpine AS runtime
WORKDIR /app
ENV NODE_ENV=production PORT=3001
COPY --from=build /app/.next/standalone ./
COPY --from=build /app/.next/static ./.next/static
COPY --from=build /app/public ./public

EXPOSE 3001
CMD ["node", "server.js"]
