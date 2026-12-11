FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .

# Inlined at build time, so the URL is the one the browser uses: http://localhost:8081, not http://web-bff:8081.
ARG NEXT_PUBLIC_BFF_URL
ARG NEXT_PUBLIC_EXCHANGE_NAME
ARG NEXT_PUBLIC_GOOGLE_CLIENT_ID=
ENV NEXT_PUBLIC_BFF_URL=$NEXT_PUBLIC_BFF_URL \
    NEXT_PUBLIC_EXCHANGE_NAME=$NEXT_PUBLIC_EXCHANGE_NAME \
    NEXT_PUBLIC_GOOGLE_CLIENT_ID=$NEXT_PUBLIC_GOOGLE_CLIENT_ID
RUN npm run build

FROM node:22-alpine AS runtime
WORKDIR /app
ENV NODE_ENV=production
COPY --from=build /app/.next/standalone ./
COPY --from=build /app/.next/static ./.next/static
COPY --from=build /app/public ./public

EXPOSE 3000
CMD ["node", "server.js"]
