FROM golang:1.27-alpine AS build
WORKDIR /src/mock
COPY mock/ ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /holyarrs-mock .

FROM scratch
COPY --from=build /holyarrs-mock /holyarrs-mock
COPY scripts/screenshots/art /art
ENV MOCK_ART=/art
USER 65534:65534
EXPOSE 6270
ENTRYPOINT ["/holyarrs-mock"]
