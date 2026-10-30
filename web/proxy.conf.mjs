// Same as nginx in production: the app and /api share an origin, so drop Origin before it reaches
// Spring, which would otherwise compare it with the proxied Host and refuse POSTs from any address
// but localhost (e.g. a phone on the LAN) as a failed CORS check.
export default {
  '/api': {
    target: 'http://localhost:8080',
    secure: false,
    changeOrigin: false,
    configure: (proxy) => proxy.on('proxyReq', (req) => req.removeHeader('origin')),
  },
};
