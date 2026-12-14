# On the go with Tailscale
With [Tailscale](action:tailscale) you can reach your Pi from anywhere – without port forwarding on the router.

## Setup
1. In the Tailscale tile tap **Install Tailscale**.
2. Tap **Log in** and confirm in the browser with your Tailscale account.
3. Install the Tailscale app on the phone and log in with the same account.

PiCommand enters the new Tailscale address automatically as the **on-the-go address**. If the Pi is not reachable at home, PiCommand switches to this address by itself.

## Options
- **Share home network** – reach NAS, router and other devices on the go (approve it in the Tailscale admin console afterwards)
- **Exit node** – route all internet traffic through your home when on the go
- Tip: choose "Disable key expiry" for the Pi in the Tailscale admin console so it is not logged out after months.
