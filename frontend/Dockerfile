# Build context = thư mục frontend/ (xem docker-compose.yml)
# Build thử trên máy: docker build -t tourdulich-web frontend

# ---------- Giai đoạn 1: biên dịch React (Vite) ----------
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---------- Giai đoạn 2: nginx phục vụ file tĩnh và chuyển /api sang backend ----------
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
