# Binario estático (SQLite en Go puro, sin cgo) sobre una imagen vacía.
FROM golang:1.24-alpine AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /kbteeth-api .

FROM scratch
COPY --from=build /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/
COPY --from=build /kbteeth-api /kbteeth-api
ENV ADDR=:8080 DB_PATH=/data/kbteeth.db
VOLUME /data
EXPOSE 8080
USER 65534:65534
ENTRYPOINT ["/kbteeth-api"]
