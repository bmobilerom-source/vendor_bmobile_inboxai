# BMobile Inbox AI — drop-in product include for LineageOS and other AOSP-based ROMs.
# Usage (device or product makefile):
#   $(call inherit-product-if-exists, vendor/bmobile/inboxai/inboxai.mk)
#
# Optional: also package Study Helper model share peer:
#   PRODUCT_PACKAGES += BMobileTutor
#
# Full steps: vendor/bmobile/inboxai/PORTING.md

PRODUCT_PACKAGES += \
    BMobileInboxAi

# Branding Studio ROM apps page: drop unchecked packages from this makefile's list.
-include vendor/branding/filter-packages.mk
