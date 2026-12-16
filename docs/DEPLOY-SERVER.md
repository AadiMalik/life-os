# Putting the chat server online

The chat server (`server/`) runs on one small Linux machine with Docker. Caddy in front of it
gets a free HTTPS certificate from Let's Encrypt and renews it by itself.

You need:

1. **A Linux server with a public IP.** It can be free:
   - Oracle Cloud "Always Free": an Ampere (ARM) VM with up to 4 cores and 24 GB RAM costs
     nothing. A card is needed to sign up, but Always Free resources are not charged.
   - Or any small VPS (1 GB RAM is plenty), e.g. Hetzner CX22 (about €4 a month).
   Choose Ubuntu 24.04. Open ports **80** and **443** (TCP) in the provider's firewall
   (on Oracle: the subnet's security list *and* `sudo iptables` rules, see below).
2. **A name for it.** Free: a DuckDNS subdomain (`yourname.duckdns.org`), pointed at the
   server's IP on duckdns.org. Or an A record on a domain you own (e.g. `chat.example.com`).

## Steps

On the server (over SSH):

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER && newgrp docker
git clone https://github.com/AadiMalik/life-os.git
cd life-os/server
cp .env.example .env
nano .env        # DOMAIN=yourname.duckdns.org, FIREBASE_PROJECT_ID=chat-box-d33c0
docker compose up -d --build
```

Check it: open `https://yourname.duckdns.org/health` in a browser; it should say `{"ok":true}`.
Logs: `docker compose logs -f server`.

Oracle Cloud only: Ubuntu images there block ports in iptables too:

```bash
sudo iptables -I INPUT 6 -p tcp --dport 80 -j ACCEPT
sudo iptables -I INPUT 6 -p tcp --dport 443 -j ACCEPT
sudo netfilter-persistent save
```

## Point the app at it

The address is built into the app. In GitHub: repository **Settings > Secrets and variables >
Actions > Variables > New repository variable**, name `LIFEOS_CHAT_SERVER`, value
`https://yourname.duckdns.org`. The next build on `main` uses it (local builds:
`./gradlew assembleDebug -Plifeos.chatServer=https://yourname.duckdns.org`).

## Updating

```bash
cd life-os && git pull && cd server && docker compose up -d --build
```

## Data and privacy

- Everything lives in the Docker volume `lifeos-data` (SQLite file and encrypted media).
  Messages and files are end-to-end encrypted by the phones; the server cannot read them.
- Messages are deleted when the recipient's phone confirms it has them, and everything
  (delivered or not, media included) is deleted after 7 days. Nothing needs backing up:
  chats live on the phones.
- Deleting an account in the app deletes the user's data on the server.
- Costs: none beyond the machine. No Firebase Admin key, no paid push or SMS service.
