#!/usr/bin/env bash

# Script sinh local CA và server certificate phục vụ TLS trong môi trường phát triển local.

set -euo pipefail

CERT_DIR="infrastructure/certs/generated"
CA_KEY="${CERT_DIR}/local-ca.key"
CA_CERT="${CERT_DIR}/local-ca.crt"
SERVER_KEY="${CERT_DIR}/local-server.key"
SERVER_CSR="${CERT_DIR}/local-server.csr"
SERVER_CERT="${CERT_DIR}/local-server.crt"
OPENSSL_CONFIG="${CERT_DIR}/local-server-openssl.cnf"

mkdir -p "${CERT_DIR}"

if ! command -v openssl >/dev/null 2>&1; then
  echo "ERROR: openssl is required but not found." >&2
  exit 1
fi

cat >"${OPENSSL_CONFIG}" <<'CONFIG'
[ req ]
default_bits       = 2048
prompt             = no
default_md         = sha256
distinguished_name = dn
req_extensions     = req_ext

[ dn ]
C  = VN
ST = Local
L  = Local
O  = Digital Lending MVP Local
OU = Local Development
CN = digital-lending.local

[ req_ext ]
subjectAltName = @alt_names

[ alt_names ]
DNS.1 = localhost
DNS.2 = bff.local
DNS.3 = saga.local
DNS.4 = simulator.local
DNS.5 = keycloak.local
IP.1  = 127.0.0.1
CONFIG

echo "Generating local CA..."
openssl genrsa -out "${CA_KEY}" 4096

openssl req -x509 \
  -new \
  -nodes \
  -key "${CA_KEY}" \
  -sha256 \
  -days 365 \
  -subj "/C=VN/ST=Local/L=Local/O=Digital Lending MVP Local/OU=Local Development/CN=Digital Lending MVP Local CA" \
  -out "${CA_CERT}"

echo "Generating local server key and CSR..."
openssl genrsa -out "${SERVER_KEY}" 2048

openssl req -new \
  -key "${SERVER_KEY}" \
  -out "${SERVER_CSR}" \
  -config "${OPENSSL_CONFIG}"

echo "Signing local server certificate..."
openssl x509 -req \
  -in "${SERVER_CSR}" \
  -CA "${CA_CERT}" \
  -CAkey "${CA_KEY}" \
  -CAcreateserial \
  -out "${SERVER_CERT}" \
  -days 365 \
  -sha256 \
  -extensions req_ext \
  -extfile "${OPENSSL_CONFIG}"

chmod 600 "${CA_KEY}" "${SERVER_KEY}"
chmod 644 "${CA_CERT}" "${SERVER_CERT}"

echo "LOCAL_CERTS_READY"
echo "CA certificate:     ${CA_CERT}"
echo "Server certificate: ${SERVER_CERT}"
echo "Server key:         ${SERVER_KEY}"
echo
echo "These files are for local development only."
echo "Do not commit generated private keys or certificates."
