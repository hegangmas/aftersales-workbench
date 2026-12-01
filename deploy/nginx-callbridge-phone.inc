# Include inside the workbench server block. Java retains its private phone listener on 8000.
location = /callbridge-phone/health {
    proxy_pass http://127.0.0.1:8000/health;
}

location = /callbridge-phone/ws {
    proxy_pass http://127.0.0.1:8000/ws;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_read_timeout 180s;
    proxy_send_timeout 180s;
}

location = /callbridge-phone/api/upload {
    proxy_pass http://127.0.0.1:8000/api/upload;
    proxy_http_version 1.1;
    client_max_body_size 52m;
    proxy_read_timeout 120s;
}

location ^~ /callbridge-phone/ {
    return 404;
}
