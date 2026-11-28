# Include inside the existing location /stream/ block after proxy_pass.
# Keep the complete signed URI as the key; the Go response sets an absolute
# X-Accel-Expires deadline that cannot outlive the signature.
proxy_cache photo_images;
proxy_cache_key "$scheme$host$request_uri";
proxy_cache_lock on;
proxy_cache_use_stale off;
add_header X-Photo-Cache $upstream_cache_status always;
