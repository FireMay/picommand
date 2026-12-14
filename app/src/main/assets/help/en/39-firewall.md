# Firewall & Fail2ban
Under [Firewall](action:firewall) you protect the Pi in two steps.

## Firewall (ufw)
The firewall only lets in connections you allow.
1. **Install firewall** (once)
2. **Set up firewall** – SSH always stays allowed so you do not lock yourself out
3. Tick the detected services (e.g. Pi-hole, Home Assistant) that should stay reachable
4. Optionally **only from the home network and Tailscale** – then nobody from outside reaches these services

Single rules can be deleted later; **Switch off** opens everything again.

Note: Docker containers with published ports bypass the firewall.

## Fail2ban
Bans addresses that try wrong SSH passwords several times (10 minutes after 5 failures). You see banned addresses in PiCommand and can unban them.
