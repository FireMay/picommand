# Docker on the Pi
## What is Docker?
Docker runs programs as ready-made **containers**. Each container brings everything the program needs, so there is nothing to set up by hand and programs don't get in each other's way.

Popular on the Pi are, for example, Pi-hole, Home Assistant, Nextcloud, Zigbee2MQTT, Node-RED and Jellyfin.

## Which Pi is suitable?
- **Pi 4 and Pi 5:** very well suited
- **Pi 3 and Pi Zero 2 W:** works, but only with a few small containers
- **Pi Zero (first generation) and Pi 1:** not suitable, Docker no longer officially supports these processors

A 64-bit Raspberry Pi OS works best.

## Install
The easiest way: open [Docker](action:docker) and tap **Install Docker**. PiCommand runs the official install script and adds your user to the "docker" group.

Manually in the [Terminal](action:terminal):
```
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker $USER
```
Then reboot the Pi once.

## First test
```
docker run --rm hello-world
```
If you see "Hello from Docker!", everything is ready.

## Containers with Docker Compose
Most guides use a `docker-compose.yml` file. Create a folder, save the file there (e.g. with [Files](action:files)) and run in the terminal:
```
docker compose up -d
```
The container then shows up in PiCommand under [Docker](action:docker).

## New versions
In [Docker](action:docker), **Check for new versions** looks for newer images of your containers. Running containers are not changed. Afterwards you see which containers are outdated and can switch them to the new version with **Update now** – including Docker Compose containers. Settings and data in mounted folders are kept.

Ready-made programs like Pi-hole or Uptime Kuma are even easier to install via the [App Store](action:appstore).
