FROM mcr.microsoft.com/dotnet/sdk:10.0.404 AS build
WORKDIR /src
COPY gateway/global.json gateway/EnglishWei.csproj gateway/packages.lock.json ./
RUN dotnet restore --locked-mode
COPY gateway/ ./
RUN dotnet publish -c Release --no-restore -o /out
FROM mcr.microsoft.com/dotnet/aspnet:10.0
WORKDIR /app
COPY --from=build /out/ ./
RUN mkdir /app/keys && chown app:app /app/keys
USER app
ENTRYPOINT ["dotnet","EnglishWei.dll"]
