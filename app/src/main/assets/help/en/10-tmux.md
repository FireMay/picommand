# tmux: a terminal that never forgets
Normally a dropped connection ends all programs in the terminal. With **tmux** they keep running on the Pi – PiCommand automatically reconnects to the same session afterwards.

## Set up
1. In the [Terminal](action:terminal):
```
sudo apt install tmux
```
2. In [Edit connection](action:edit) tick **Start terminal in tmux**.

## Useful keys (Ctrl+B, then …)
- **[** – scroll back (quit with **q**)
- **c** – new window, **n** – next window
- **d** – detach, the session keeps running
