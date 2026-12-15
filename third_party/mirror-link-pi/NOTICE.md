Reference: https://github.com/rsyrnicki/mirror-link-pi
Pinned commit: 7319b5da4d0df88f8d74b3196163cbe40b0d6043
Authors named upstream: Robert Sirnicki, Daniel Maksymilian.
Upstream license: GPL-3.0 (full text in LICENSE).

ReferenceMirrorLinkWire.java adapts framing/display/ByeBye ideas from
src/mlpi/mirrorlink_vnc.py and the configuration exchange from src/mlpi/rfb.py.
The Android adapter uses our bounded local-only networking and generated screens.
It does not contain upstream/OEM credentials, claim certification, implement the
upstream Pi gadget/phone-mode deployment, or implement audio transport.

S6AudioHomeList.java and tools/make_s6_listing.py additionally adapt
src/mlpi/soap.py render_app_listing for the isolated s6-audio-home metadata
experiment. Its legacy trustLevel values are experimental wire values, not
certification. RTP entries have no media transport; launches explicitly fail.
The default/reference modes remain unchanged.
