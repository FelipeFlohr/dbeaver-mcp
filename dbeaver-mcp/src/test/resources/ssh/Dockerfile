FROM alpine:3.22

ARG ALLOW_TCP_FORWARDING=yes

RUN apk add --no-cache openssh-server openssh-keygen putty \
 && ssh-keygen -A \
 && adduser -D -s /bin/sh tunnel \
 && echo 'tunnel:tunnel-password' | chpasswd \
 && mkdir -p /home/tunnel/.ssh /keys \
 && printf 'key-passphrase' > /tmp/passphrase \
 && ssh-keygen -q -t ed25519 -N '' -C ed25519 -f /keys/ed25519 \
 && ssh-keygen -q -t rsa -b 3072 -N 'key-passphrase' -C rsa-openssh -f /keys/rsa_openssh \
 && ssh-keygen -q -t rsa -b 3072 -m PEM -N 'key-passphrase' -C rsa-pem -f /keys/rsa_pem \
 && ssh-keygen -q -t rsa -b 3072 -N '' -C rsa-ppk -f /keys/rsa_ppk_source \
 && puttygen /keys/rsa_ppk_source -O private -o /keys/rsa.ppk --new-passphrase /tmp/passphrase \
 && cat /keys/*.pub > /home/tunnel/.ssh/authorized_keys \
 && chown -R tunnel:tunnel /home/tunnel/.ssh \
 && chmod 700 /home/tunnel/.ssh \
 && chmod 600 /home/tunnel/.ssh/authorized_keys \
 && chmod 644 /keys/* \
 && sed -i '/^AllowTcpForwarding/d;/^PasswordAuthentication/d' /etc/ssh/sshd_config \
 && printf 'PasswordAuthentication yes\nAllowTcpForwarding %s\nPermitRootLogin no\n' "$ALLOW_TCP_FORWARDING" >> /etc/ssh/sshd_config

EXPOSE 22

CMD ["/usr/sbin/sshd", "-D", "-e"]
