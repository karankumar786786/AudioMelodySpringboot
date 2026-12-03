"""Chhote shortcut functions."""
from django.shortcuts import get_object_or_404 as django_get_object_or_404


def get_object_or_404(klass, *args, **kwargs):
    """Object lao ya 404 do. Saare views yahi use karte hain, isliye tests ek hi jagah
    (core.shortcuts.django_get_object_or_404) patch karke DB ke bina chal jaate hain."""
    return django_get_object_or_404(klass, *args, **kwargs)
