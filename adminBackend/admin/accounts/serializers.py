"""accounts ke serializers: model rows ko JSON me badalte hain."""
from rest_framework import serializers
from .models import Admin, Session, User


class AdminSerializer(serializers.ModelSerializer):
    """Admin row ko JSON me badalta hai (admin dashboard ke profile ke liye)."""
    userName = serializers.CharField(source="name", required=False, allow_null=True)
    name = serializers.CharField(required=False, allow_null=True)
    createdAt = serializers.DateTimeField(source="created_at", format="%Y-%m-%dT%H:%M:%S", required=False)
    updatedAt = serializers.DateTimeField(source="updated_at", format="%Y-%m-%dT%H:%M:%S", required=False)

    class Meta:
        model = Admin
        fields = [
            "id",
            "userName",
            "name",
            "email",
            "role",
            "status",
            "createdAt",
            "updatedAt",
        ]


class UserSerializer(serializers.ModelSerializer):
    """User row ko JSON me badalta hai (accounts list ke liye)."""
    userName = serializers.CharField(source="user_name", required=False, allow_null=True)
    role = serializers.CharField(read_only=True)
    createdAt = serializers.DateTimeField(source="created_at", format="%Y-%m-%dT%H:%M:%S", required=False)
    # Users list view context["user_counts"] me {user_id: {...}} deta hai; na ho to 0
    playlistCount = serializers.SerializerMethodField()
    likeCount = serializers.SerializerMethodField()
    deviceCount = serializers.SerializerMethodField()

    class Meta:
        model = User
        fields = [
            "id",
            "userName",
            "email",
            "role",
            "status",
            "createdAt",
            "playlistCount",
            "likeCount",
            "deviceCount",
        ]

    def _count(self, obj, key: str) -> int:
        """context se is user ki ek ginti."""
        return int(self.context.get("user_counts", {}).get(obj.id, {}).get(key, 0))

    def get_playlistCount(self, obj) -> int:
        return self._count(obj, "playlists")

    def get_likeCount(self, obj) -> int:
        return self._count(obj, "likes")

    def get_deviceCount(self, obj) -> int:
        return self._count(obj, "devices")


class UserSessionSerializer(serializers.ModelSerializer):
    """User ke ek device session ko JSON me badalta hai."""
    deviceId = serializers.CharField(source="device_id")
    deviceName = serializers.CharField(source="device_name", required=False, allow_null=True)
    ipAddress = serializers.CharField(source="ip_address", required=False, allow_null=True)
    location = serializers.CharField(required=False, allow_null=True)
    lastActiveAt = serializers.DateTimeField(source="last_active_at", format="%Y-%m-%dT%H:%M:%S", required=False, allow_null=True)
    expiresAt = serializers.DateTimeField(source="expires_at", format="%Y-%m-%dT%H:%M:%S")
    createdAt = serializers.DateTimeField(source="created_at", format="%Y-%m-%dT%H:%M:%S")
    updatedAt = serializers.DateTimeField(source="updated_at", format="%Y-%m-%dT%H:%M:%S")

    class Meta:
        model = Session
        fields = [
            "id",
            "deviceId",
            "deviceName",
            "ipAddress",
            "location",
            "lastActiveAt",
            "expiresAt",
            "createdAt",
            "updatedAt",
        ]
