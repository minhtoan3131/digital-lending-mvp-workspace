## Local Certificates

Thư mục này dành cho local CA và certificate dùng trong môi trường Docker Compose local.

### Dự kiến sử dụng về sau

Certificate local có thể phục vụ các hostname:

```text
bff.local
saga.local
simulator.local
keycloak.local
````

### Không commit

Không commit các file nhạy cảm như:

```text
*.key
*.pem
*.p12
*.jks
*.crt
*.csr
*.srl
```


