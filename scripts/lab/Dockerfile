# QEMU for the test lab. Never shipped.
FROM debian:trixie
RUN apt-get update && apt-get install -y --no-install-recommends qemu-system-x86 qemu-utils genisoimage openssh-client ca-certificates curl python3 && rm -rf /var/lib/apt/lists/*
