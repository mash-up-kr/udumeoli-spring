# Photo stream cache

The Go image service validates signed `/stream/` URLs and sends
`X-Accel-Expires` with an absolute deadline one second before the signature
expires. Nginx uses the full signed URL as its cache key. Only successful
image responses are cached. Do not enable stale responses or remove the
`expires` and `sig` query parameters from the key.
Browsers receive `Cache-Control: private, no-store`: only Nginx keeps the
image, because a browser could otherwise cache a HIT past the signed URL's
deadline.

On the API host, install `photo-cache.conf` as
`/etc/nginx/conf.d/photo-cache.conf` and `photo-stream.inc` as
`/etc/nginx/snippets/photo-stream.inc`. Add this line inside the existing
`location /stream/` block:

```nginx
include /etc/nginx/snippets/photo-stream.inc;
```

Then run `sudo nginx -t && sudo systemctl reload nginx`. Deploy the Go image
service with its bounded cache headers before enabling the Nginx cache.
