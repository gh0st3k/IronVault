# The web app image: Node builds the Angular app, then nginx serves the files and passes /api/ to the API
FROM node:26-alpine AS build
WORKDIR /web
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build

FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/dist/ironvault/browser /usr/share/nginx/html
EXPOSE 4200
