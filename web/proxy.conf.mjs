// Same as nginx in production: the app and /api share an origin, so drop Origin before it reaches
// Spring, which would otherwise compare it with the proxied Host and refuse POSTs from any address
// but localhost (e.g. a phone on the LAN) as a failed CORS check.
// API_TARGET overrides the backend address; TILES_TARGET serves the self-hosted base map under /tiles
// (e.g. `npx http-server infra/tiles/dist -p 8099`, with styles built for TILES_URL=http://localhost:4200/tiles).
const proxy = {
  '/api': {
    target: process.env.API_TARGET ?? 'http://localhost:8080',
    secure: false,
    changeOrigin: false,
    configure: (proxy) => proxy.on('proxyReq', (req) => req.removeHeader('origin')),
  },
};
if (process.env.TILES_TARGET) {
  proxy['/tiles'] = { target: process.env.TILES_TARGET, secure: false, pathRewrite: { '^/tiles': '' } };
}
export default proxy;
