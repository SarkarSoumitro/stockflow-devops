FROM mcr.microsoft.com/playwright:v1.56.1-noble
WORKDIR /suite
COPY package*.json ./
RUN npm ci --ignore-scripts
COPY browser.spec.js .
CMD ["./node_modules/.bin/playwright","test","--workers=1","--reporter=list"]
