"""Admin API ke end-to-end tests: webhooks, delete chain, accounts, admin login flow aur OTP limit."""
import os
import django

os.environ.setdefault("DJANGO_SETTINGS_MODULE", "admin.settings")
django.setup()

import io
import time
from unittest.mock import patch, MagicMock
from typing import TYPE_CHECKING, Any
from django.conf import settings
from django.core.management import call_command
from django.test import SimpleTestCase

if TYPE_CHECKING:
    from rest_framework.test import APIClient as _BaseAPIClient
    class APIClient(_BaseAPIClient):
        def get(self, *args: Any, **kwargs: Any) -> Any: ...
        def post(self, *args: Any, **kwargs: Any) -> Any: ...
        def put(self, *args: Any, **kwargs: Any) -> Any: ...
        def patch(self, *args: Any, **kwargs: Any) -> Any: ...
        def delete(self, *args: Any, **kwargs: Any) -> Any: ...
        def options(self, *args: Any, **kwargs: Any) -> Any: ...
else:
    from rest_framework.test import APIClient
from accounts.models import Admin, Session, User
from catalog.models import Artist, Playlist, Song, SongMetadata
from jobs.models import DeleteJob, Job
from core.helpers import format_ms, format_paginated_response, to_job_progress_dto
from core.services import (
    AlgoliaService,
    ImageKitService,
    PaginationMetadataService,
    RecombeeService,
    RedisService,
    S3Service,
)
from catalog.serializers import SongSerializer
from jobs.serializers import JobSerializer


class AdminHelperAndAuthTests(SimpleTestCase):
    def test_format_ms(self):
        self.assertEqual(format_ms(None), "-")
        self.assertEqual(format_ms(500), "500ms")
        self.assertEqual(format_ms(1500), "1.5s")

    def test_format_paginated_response(self):
        metadata = MagicMock()
        metadata.id = "meta-123"
        metadata.entity_name = "SONG"
        metadata.total_count = 42
        metadata.active_count = 30
        metadata.blocked_count = 0
        metadata.deleted_count = 12

        res = format_paginated_response(
            content=[{"id": "1", "title": "Test"}],
            page=0,
            size=10,
            metadata=metadata
        )
        self.assertEqual(res["page"], 0)
        self.assertEqual(res["size"], 10)
        self.assertEqual(len(res["content"]), 1)
        self.assertEqual(res["paginationMetaData"]["entityName"], "SONG")
        self.assertEqual(res["paginationMetaData"]["totalCount"], 42)
        self.assertEqual(res["paginationMetaData"]["activeCount"], 30)

    def test_admin_session_authentication_unauthorized(self):
        anon_client = APIClient()
        resp = anon_client.get("/admin/dashboard/stats")
        self.assertIn(resp.status_code, [401, 403])


def make_test_session(user_id="user_admin_123", email="admin@example.com", role="ADMIN"):
    sid = f"test_sess_{user_id}_{role}"
    RedisService._MEMORY_SESSIONS[sid] = {
        "sessionId": sid,
        "userId": user_id,
        "email": email,
        "userName": "Test Admin",
        "role": role,
        "status": "ACTIVE",
        "expiresAt": time.time() + 7200,
    }
    return sid


class AdminEndpointRoutingTests(SimpleTestCase):
    client: Any

    def setUp(self):
        self.client = APIClient()
        self.session_id = make_test_session("user_admin_123", "admin@example.com", "ADMIN")
        self.client.credentials(HTTP_X_SESSION_ID=self.session_id)

    def test_dashboard_stats(self):
        with patch.object(PaginationMetadataService, "get_metadata", return_value=None), \
             patch.object(Song, "objects") as mock_song, \
             patch.object(Artist, "objects") as mock_artist, \
             patch.object(Playlist, "objects") as mock_playlist, \
             patch.object(User, "objects") as mock_user, \
             patch.object(Job, "objects") as mock_job, \
             patch.object(SongMetadata, "objects") as mock_metadata, \
             patch.object(SongSerializer, "data", []), \
             patch.object(JobSerializer, "data", []), \
             patch.object(RedisService, "get_queue_backpressure_summary") as mock_redis, \
             patch("dashboard.views.catalog_health.filter_by_issues") as mock_issues, \
             patch("dashboard.views.Admin.objects") as mock_admins, \
             patch("dashboard.views.UserPlaylist.objects") as mock_user_pl:

            # Mock queryset ka .count() bhi mock hota hai, jo JSON me kabhi khatam nahi hota; asli number do
            mock_issues.return_value.count.return_value = 3
            mock_admins.count.return_value = 3
            mock_admins.filter.return_value.count.return_value = 1
            mock_user_pl.count.return_value = 21
            mock_user_pl.values.return_value.distinct.return_value.count.return_value = 11
            mock_song.count.return_value = 50
            mock_song.filter.return_value.count.return_value = 40
            mock_song.filter.return_value.select_related.return_value.order_by.return_value = []
            mock_artist.count.return_value = 10
            mock_artist.filter.return_value.count.return_value = 10
            mock_playlist.count.return_value = 5
            mock_playlist.filter.return_value.count.return_value = 5
            mock_user.count.return_value = 100
            mock_user.filter.return_value.count.return_value = 90
            mock_job.count.return_value = 15
            mock_job.filter.return_value.count.return_value = 2
            mock_job.all.return_value.order_by.return_value = []
            mock_metadata.aggregate.return_value = {"total": 12500}
            mock_redis.return_value = {"totalQueued": 0, "overallStatus": "HEALTHY", "queues": []}

            response = self.client.get("/admin/dashboard/stats")
            self.assertEqual(response.status_code, 200)
            data = response.json()
            self.assertIn("totalArtists", data)
            self.assertIn("totalSongs", data)
            self.assertIn("totalStreams", data)
            self.assertEqual(data["totalStreams"], 12500)
            self.assertIn("totalPlaylists", data)
            self.assertIn("totalUsers", data)
            self.assertIn("totalJobs", data)
            self.assertIn("queueStats", data)
            # Redesign wale naye fields
            self.assertIn("topSongs", data)
            self.assertIn("mostPlayedSong", data)
            self.assertIn("signupsByMonth", data)
            self.assertEqual(data["catalogIssueCount"], 3)
            self.assertEqual(data["topSongs"], [])
            self.assertIsNone(data["mostPlayedSong"])
            self.assertEqual(data["recentUploads"], [])
            self.assertEqual(data["adminCount"], 3)
            self.assertEqual(data["superAdminCount"], 1)
            self.assertEqual(data["usersWithPlaylists"], 11)
            self.assertEqual(data["userPlaylistsTotal"], 21)

    def test_queue_metrics(self):
        with patch.object(RedisService, "get_queue_backpressure_summary") as mock_queue:
            mock_queue.return_value = {
                "totalQueued": 5,
                "overallStatus": "HEALTHY",
                "queues": []
            }
            response = self.client.get("/admin/jobs/queues")
            self.assertEqual(response.status_code, 200)
            data = response.json()
            self.assertEqual(data["overallStatus"], "HEALTHY")

    def test_account_block_unauthorized(self):
        client = APIClient()
        resp = client.post("/admin/account/test@example.com/block")
        self.assertIn(resp.status_code, [401, 403])

    def test_internal_webhook_upload_url_requires_auth(self):
        with patch.object(S3Service, "generate_presigned_upload_url", return_value="https://s3.example.com/upload"):
            resp = APIClient().get("/webhook/internal/song-upload-url")
            self.assertIn(resp.status_code, [401, 403])

    def test_internal_webhook_upload_url(self):
        # pyrefly: ignore[missing-import]
        from core.authentication import AdminUser
        with patch.object(S3Service, "generate_presigned_upload_url", return_value="https://s3.example.com/upload"):
            client = APIClient()
            client.force_authenticate(user=AdminUser(user_id="admin-1", email="admin@example.com", role="ADMIN"))
            resp = client.get("/webhook/internal/song-upload-url")
            self.assertEqual(resp.status_code, 200)
            data = resp.json()
            self.assertIn("key", data)
            self.assertIn("preSignedUrl", data)

    def test_webhook_job_lifecycle(self):
        fake_job = MagicMock()
        fake_job.id = "job-123"
        fake_job.title = "Test Song"
        fake_job.artist_name = "Test Artist"
        fake_job.duration = 180
        fake_job.temp_song_key = "temp/song.mp3"
        fake_job.temp_video_key = None
        fake_job.song_key = "audios/song.mp3"
        fake_job.full_video_key = None
        fake_job.image_key = "images/art.jpg"
        fake_job.video_key = None
        fake_job.clip_start_sec = 0
        fake_job.clip_end_sec = 30
        fake_job.preview_start_time = 0
        fake_job.preview_end_time = 30
        fake_job.language = "en"
        fake_job.genre = "Pop"
        fake_job.lrclib_id = None
        fake_job.song_id = "song-123"
        fake_job.transcoding_id = "p-1"
        fake_job.transcoding_attempt = 1
        fake_job.transcoded = True
        fake_job.saved_in_search = True
        fake_job.saved_in_recommendation = True
        fake_job.is_video_reprocess = False
        fake_job.is_audio_reprocess = False
        fake_job.status = "PENDING"
        fake_job.current_stage = "QUEUED"
        fake_job.created_at = None
        fake_job.transcoding_started_at = None
        fake_job.transcoded_at = None
        fake_job.recommendation_saved_at = None
        fake_job.search_saved_at = None
        fake_job.tempo = 120.0
        fake_job.danceability = 0.75
        fake_job.energy = 0.8
        fake_job.valence = 0.6
        fake_job.acousticness = 0.1
        fake_job.instrumentalness = 0.0
        fake_job.liveness = 0.15
        fake_job.speechiness = 0.05
        fake_job.loudness = -8.0
        fake_job.key = 5
        fake_job.mode = 1
        fake_job.audio_features = None

        fake_song = MagicMock()
        fake_song.id = "song-123"
        fake_song.status = "ACTIVE"

        with patch("webhooks.views.get_object_or_404", return_value=fake_job), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_job), \
             patch.object(PaginationMetadataService, "transition_job"), \
             patch.object(PaginationMetadataService, "increment_status"), \
             patch.object(RecombeeService, "save_song"), \
             patch.object(AlgoliaService, "save_song"), \
             patch.object(S3Service, "delete_object"), \
             patch.object(SongMetadata.objects, "get_or_create"), \
             patch.object(Song.objects, "filter") as mock_song_filter, \
             patch.object(Song.objects, "create", return_value=fake_song), \
             patch.object(Artist.objects, "filter") as mock_art_filter:
            mock_song_filter.return_value.first.return_value = None
            mock_art_filter.return_value.first.return_value = None

            # 1. GET /webhook/job/{jobId}
            res_get = self.client.get("/webhook/job/job-123")
            self.assertEqual(res_get.status_code, 200)
            self.assertEqual(res_get.json()["id"], "job-123")

            # 2. POST /webhook/job/{jobId}/transcoding-started
            res_start = self.client.post("/webhook/job/job-123/transcoding-started", {"processingId": "proc-99"}, format="json")
            self.assertEqual(res_start.status_code, 200)

            # 3. POST /webhook/job/{jobId}/transcoded
            res_trans = self.client.post("/webhook/job/job-123/transcoded", {"songKey": "audios/song.mp3", "duration": 200}, format="json")
            self.assertEqual(res_trans.status_code, 200)

            # 4. POST /webhook/job/{jobId}/save-recommendation
            res_rec = self.client.post("/webhook/job/job-123/save-recommendation")
            self.assertEqual(res_rec.status_code, 200)

            # 5. POST /webhook/job/{jobId}/save-search
            res_search = self.client.post("/webhook/job/job-123/save-search")
            self.assertEqual(res_search.status_code, 200)

            # 6. POST /webhook/job/{jobId}/finalize
            res_fin = self.client.post("/webhook/job/job-123/finalize")
            self.assertEqual(res_fin.status_code, 200)

            # 7. POST /webhook/job/{jobId}/failed
            res_fail = self.client.post("/webhook/job/job-123/failed", {"reason": "Worker error"}, format="json")
            self.assertEqual(res_fail.status_code, 200)

    def test_webhook_delete_lifecycle(self):
        fake_delete_job = MagicMock()
        fake_delete_job.id = "del-job-1"
        fake_delete_job.status = "PENDING"
        fake_delete_job.started_at = None
        fake_delete_job.search_deleted_at = None
        fake_delete_job.recommendation_deleted_at = None
        fake_delete_job.imagekit_deleted_at = None
        fake_delete_job.s3_deleted_at = None
        fake_delete_job.created_at = None

        with patch("webhooks.views.find_delete_job", return_value=fake_delete_job), \
             patch("webhooks.views.find_delete_job", return_value=fake_delete_job), \
             patch.object(PaginationMetadataService, "transition_delete_job"), \
             patch.object(PaginationMetadataService, "decrement_status"), \
             patch.object(AlgoliaService, "delete_record"), \
             patch.object(RecombeeService, "delete_song"), \
             patch.object(ImageKitService, "delete_by_key"), \
             patch.object(Song.objects, "filter") as mock_song_filter:

            mock_song_filter.return_value.first.return_value = None
            mock_song_filter.return_value.__iter__.return_value = []

            # 1. delete-search
            res_search = self.client.post("/webhook/delete/SONG/song-123/delete-search")
            self.assertEqual(res_search.status_code, 200)

            # 2. delete-recommendation
            res_rec = self.client.post("/webhook/delete/SONG/song-123/delete-recommendation")
            self.assertEqual(res_rec.status_code, 200)

            # 3. delete-imagekit
            res_img = self.client.post("/webhook/delete/SONG/song-123/delete-imagekit")
            self.assertEqual(res_img.status_code, 200)

            # 4. delete-s3
            res_s3 = self.client.post("/webhook/delete/SONG/song-123/delete-s3")
            self.assertEqual(res_s3.status_code, 200)

            # 5. hard-delete
            res_hard = self.client.post("/webhook/delete/SONG/song-123/hard-delete")
            self.assertEqual(res_hard.status_code, 200)

            # 6. failed
            res_fail = self.client.post("/webhook/delete/SONG/song-123/failed", {"reason": "Delete timeout"}, format="json")
            self.assertEqual(res_fail.status_code, 200)

    def test_superadmin_role_enforcement(self):
        # 1. Normal ADMIN users ko promote nahi kar sakta (SUPER_ADMIN chahiye)
        fake_target = MagicMock()
        fake_target.role = "USER"
        with patch("accounts.views.get_object_or_404", return_value=fake_target), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_target):
            # self.client role="ADMIN" ke saath set hai
            res_upgrade_denied = self.client.post("/admin/account/target@example.com")
            self.assertEqual(res_upgrade_denied.status_code, 403)

        # 2. SUPER_ADMIN ban ke login
        super_sid = make_test_session("user_super_1", "super@example.com", "SUPER_ADMIN")
        super_client = APIClient()
        super_client.credentials(HTTP_X_SESSION_ID=super_sid)

        with patch("accounts.views.get_object_or_404", return_value=fake_target), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_target), \
             patch.object(Admin.objects, "filter") as mock_admin_filter, \
             patch.object(Admin.objects, "get_or_create", return_value=(MagicMock(), True)):
            mock_admin_filter.return_value.first.return_value = None
            res_upgrade_ok = super_client.post("/admin/account/target@example.com")
            self.assertEqual(res_upgrade_ok.status_code, 202)

        # 3. Super Admin user delete karta hai: DELETE /admin/account/<email> aur /admin/account/<email>/delete
        with patch("accounts.views.get_object_or_404", return_value=fake_target), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_target), \
             patch.object(RecombeeService, "delete_user"), \
             patch.object(RedisService, "block_user_in_redis"), \
             patch.object(PaginationMetadataService, "decrement_status"), \
             patch.object(Session.objects, "filter"), \
             patch.object(Admin.objects, "filter"):
            fake_target.delete = MagicMock()
            res_del_1 = super_client.delete("/admin/account/target@example.com")
            self.assertEqual(res_del_1.status_code, 204)

            res_del_2 = super_client.delete("/admin/account/target@example.com/delete")
            self.assertEqual(res_del_2.status_code, 204)

    def test_account_sessions_management(self):
        from datetime import datetime
        fake_user = MagicMock()
        fake_user.id = "u-123"
        fake_user.email = "client@example.com"

        user = User(id="u-123", email="client@example.com")
        fake_session = Session(
            id="sess-1",
            user=user,
            device_id="device-android-1",
            device_name=None,
            ip_address=None,
            location=None,
            last_active_at=None,
            expires_at=datetime.now(),
            created_at=datetime.now(),
            updated_at=datetime.now(),
        )

        with patch("accounts.views.get_object_or_404", return_value=fake_user), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_user), \
             patch.object(Session.objects, "filter") as mock_sess_filter:
            mock_sess_filter.return_value.order_by.return_value = [fake_session]
            mock_sess_filter.return_value.delete.return_value = (1, {})

            # 1. GET /admin/account/<email>/sessions
            res_list = self.client.get("/admin/account/client@example.com/sessions")
            self.assertEqual(res_list.status_code, 200)
            data = res_list.json()
            self.assertEqual(data["email"], "client@example.com")
            self.assertEqual(len(data["sessions"]), 1)
            self.assertEqual(data["sessions"][0]["deviceId"], "device-android-1")

            # 2. DELETE /admin/account/<email>/sessions/<id>
            res_revoke = self.client.delete("/admin/account/client@example.com/sessions/sess-1")
            self.assertEqual(res_revoke.status_code, 200)

            # 3. POST /admin/account/<email>/sessions/revoke-all
            res_revoke_all = self.client.post("/admin/account/client@example.com/sessions/revoke-all")
            self.assertEqual(res_revoke_all.status_code, 200)

    def test_redis_blocked_user_rejection(self):
        with patch.object(RedisService, "is_user_blocked", return_value=True):
            res = self.client.get("/admin/jobs/queues")
            self.assertIn(res.status_code, [401, 403])
            self.assertIn("blocked", str(res.data).lower())

    def test_createsuperadmin_command_execution(self):
        from io import StringIO
        from django.core.management import call_command

        out = StringIO()
        with patch.object(Admin.objects, "filter") as mock_filter, \
             patch.object(Admin.objects, "create") as mock_create:

            mock_filter.return_value.first.return_value = None
            mock_new_admin = MagicMock()
            mock_new_admin.id = "new-uuid"
            mock_new_admin.email = "testsuper@one-org.me"
            mock_new_admin.name = "SuperTest"
            mock_new_admin.role = "SUPER_ADMIN"
            mock_new_admin.status = "ACTIVE"
            mock_create.return_value = mock_new_admin

            call_command(
                "createsuperadmin",
                email="testsuper@one-org.me",
                username="SuperTest",
                stdout=out
            )
            output = out.getvalue()
            self.assertIn("Successfully created new SUPER_ADMIN user in admin_users table", output)
            self.assertIn("You can now log in directly via the Admin Frontend", output)
            self.assertNotIn("JWT", output)


class AdminAuthenticationFlowTests(SimpleTestCase):
    client: Any

    def setUp(self):
        self.client = APIClient()

    def test_admin_login_not_found(self):
        with patch.object(Admin.objects, "filter") as mock_filter:
            mock_filter.return_value.first.return_value = None
            res = self.client.post("/auth/login", {"email": "unknown@example.com"}, format="json")
            self.assertEqual(res.status_code, 404)
            self.assertIn("No admin account found", res.json()["message"])

    def test_admin_login_blocked(self):
        fake_admin = MagicMock()
        fake_admin.status = "BLOCKED"
        with patch.object(Admin.objects, "filter") as mock_filter:
            mock_filter.return_value.first.return_value = fake_admin
            res = self.client.post("/auth/login", {"email": "blocked@example.com"}, format="json")
            self.assertEqual(res.status_code, 403)
            self.assertIn("blocked", res.json()["message"].lower())

    def test_admin_login_success_and_verify_otp(self):
        fake_admin = MagicMock()
        fake_admin.id = "admin-123"
        fake_admin.email = "admin@example.com"
        fake_admin.name = "Test Admin"
        fake_admin.role = "ADMIN"
        fake_admin.status = "ACTIVE"

        with patch.object(Admin.objects, "filter") as mock_filter, \
             patch.object(RedisService, "is_user_blocked", return_value=False), \
             patch("core.services.RedisService.get_client"):


            mock_filter.return_value.first.return_value = fake_admin

            # 1. POST /auth/login
            res_login = self.client.post("/auth/login", {"email": "admin@example.com"}, format="json")
            self.assertEqual(res_login.status_code, 200)
            data_login = res_login.json()
            self.assertIn("tempToken", data_login)
            temp_token = data_login["tempToken"]

            # Bana hua OTP cache se padho
            from core.services import AdminAuthService
            otp_data = AdminAuthService.get_otp("admin@example.com")
            self.assertIsNotNone(otp_data)
            otp_code = otp_data["otp"]

            # 2. POST /auth/verify-otp galat OTP ke saath
            res_bad_otp = self.client.post(
                "/auth/verify-otp",
                {"otp": "000000"},
                HTTP_X_TEMP_TOKEN=temp_token,
                format="json"
            )
            self.assertEqual(res_bad_otp.status_code, 400)

            # 3. POST /auth/verify-otp sahi OTP ke saath
            res_verify = self.client.post(
                "/auth/verify-otp",
                {"otp": otp_code},
                HTTP_X_TEMP_TOKEN=temp_token,
                format="json"
            )
            self.assertEqual(res_verify.status_code, 200)
            tokens = res_verify.json()
            self.assertIn("sessionId", tokens)
            self.assertIn("refreshSessionId", tokens)
            self.assertIn("sessionId", tokens)
            self.assertIn("admin_session", res_verify.cookies)

            # 4. Bearer token ke bajaye HttpOnly cookie se login
            cookie_client = APIClient()
            cookie_client.cookies["admin_session"] = res_verify.cookies["admin_session"].value
            res_cookie_profile = cookie_client.get("/api/user/profile")
            self.assertEqual(res_cookie_profile.status_code, 200)
            self.assertEqual(res_cookie_profile.json()["email"], "admin@example.com")

            # 4b. Web app (X-Admin-Client: web) ko sirf cookies milti hain, body me session IDs nahi
            res_cookie_profile_web = cookie_client.get("/api/user/profile", HTTP_X_ADMIN_CLIENT="web")
            self.assertEqual(res_cookie_profile_web.status_code, 200)
            self.assertNotIn("sessionId", res_cookie_profile_web.json())
            self.assertIn("sessionId", res_cookie_profile.json())

            # 4b. Web app (X-Admin-Client: web) ko sirf cookies milti hain, body me session IDs nahi
            res_cookie_profile_web = cookie_client.get("/api/user/profile", HTTP_X_ADMIN_CLIENT="web")
            self.assertEqual(res_cookie_profile_web.status_code, 200)
            self.assertNotIn("sessionId", res_cookie_profile_web.json())
            self.assertIn("sessionId", res_cookie_profile.json())

            # 5. POST /auth/logout session band karta hai
            res_logout = cookie_client.post("/auth/logout")
            self.assertEqual(res_logout.status_code, 200)

            # Check: band session se protected views nahi khulte
            res_revoked = cookie_client.get("/api/user/profile")
            self.assertIn(res_revoked.status_code, [401, 403])

    def test_otp_brute_force_lockout(self):
        from core.services import AdminAuthService
        fake_admin = MagicMock()
        fake_admin.id = "admin-lockout"
        fake_admin.email = "lockout@example.com"
        fake_admin.name = "Lockout Admin"
        fake_admin.role = "ADMIN"
        fake_admin.status = "ACTIVE"

        with patch.object(Admin.objects, "filter") as mock_filter, \
             patch.object(RedisService, "is_user_blocked", return_value=False), \
             patch("core.services.RedisService.get_client"):

            mock_filter.return_value.first.return_value = fake_admin
            res_login = self.client.post("/auth/login", {"email": "lockout@example.com"}, format="json")
            temp_token = res_login.json()["tempToken"]

            # 4 baar fail (400)
            for _ in range(4):
                res_fail = self.client.post("/auth/verify-otp", {"otp": "000000"}, HTTP_X_TEMP_TOKEN=temp_token, format="json")
                self.assertEqual(res_fail.status_code, 400)

            # 5vi baar max_attempts paar, isliye 429
            res_lockout = self.client.post("/auth/verify-otp", {"otp": "000000"}, HTTP_X_TEMP_TOKEN=temp_token, format="json")
            self.assertEqual(res_lockout.status_code, 429)
            self.assertIn("exceeded", res_lockout.json()["message"].lower())

    def test_admin_profile_patch_update(self):
        fake_admin = MagicMock()
        fake_admin.id = "admin-patch-1"
        fake_admin.email = "patch@example.com"
        fake_admin.name = "Old Name"
        fake_admin.role = "ADMIN"
        fake_admin.status = "ACTIVE"

        with patch.object(Admin.objects, "filter") as mock_filter:
            mock_filter.return_value.first.return_value = fake_admin

            sid = make_test_session(fake_admin.id, fake_admin.email, "ADMIN")
            client = APIClient()
            client.credentials(HTTP_X_SESSION_ID=sid)

            res = client.patch("/api/user/profile", {"name": "Updated Admin Name"}, format="json")
            self.assertEqual(res.status_code, 200)
            self.assertEqual(fake_admin.name, "Updated Admin Name")

    def test_global_search_api(self):
        authed_client = APIClient()
        sid = make_test_session("admin-1", "a@b.com", "ADMIN")
        authed_client.credentials(HTTP_X_SESSION_ID=sid)

        with patch.object(Song.objects, "filter") as mock_songs, \
             patch.object(Artist.objects, "filter") as mock_artists, \
             patch.object(Playlist.objects, "filter") as mock_playlists:

            mock_songs.return_value.order_by.return_value = []
            mock_artists.return_value.order_by.return_value = []
            mock_playlists.return_value.order_by.return_value = []

            res = authed_client.get("/api/search?q=melody")
            self.assertEqual(res.status_code, 200)
            data = res.json()
            self.assertIn("songs", data)
            self.assertIn("artists", data)
            self.assertIn("playlists", data)

    def test_artist_songs_api(self):
        authed_client = APIClient()
        sid = make_test_session("admin-1", "a@b.com", "ADMIN")
        authed_client.credentials(HTTP_X_SESSION_ID=sid)

        fake_artist = MagicMock()
        fake_artist.id = "art-1"
        fake_artist.name = "Test Artist"

        with patch("catalog.views.get_object_or_404", return_value=fake_artist), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_artist), \
             patch.object(Song.objects, "filter") as mock_songs, \
             patch.object(PaginationMetadataService, "get_metadata", return_value=None):

            mock_slice = MagicMock()
            mock_slice.__iter__.return_value = iter([])
            mock_qs = MagicMock()
            mock_qs.count.return_value = 0
            mock_qs.order_by.return_value.__getitem__.return_value = mock_slice
            mock_songs.return_value.select_related.return_value = mock_qs

            res = authed_client.get("/api/artists/art-1/songs?page=0&size=200")
            self.assertEqual(res.status_code, 200)
            data = res.json()
            self.assertIn("content", data)
            self.assertIn("paginationMetaData", data)

    def test_sync_metadata_endpoints(self):
        authed_client = APIClient()
        sid = make_test_session("admin-1", "a@b.com", "SUPER_ADMIN")
        authed_client.credentials(HTTP_X_SESSION_ID=sid)

        fake_res = {"SongsEntity": {"totalCount": 10}}
        with patch.object(PaginationMetadataService, "sync_all_metadata", return_value=fake_res):
            res1 = authed_client.post("/admin/jobs/sync-metadata")
            self.assertEqual(res1.status_code, 200)
            self.assertEqual(res1.json(), fake_res)

            res2 = authed_client.post("/admin/sync-metadata")
            self.assertEqual(res2.status_code, 200)
            self.assertEqual(res2.json(), fake_res)

    def test_sync_pagination_metadata_command(self):
        fake_res = {"SongsEntity": {"totalCount": 10}}
        with patch.object(PaginationMetadataService, "sync_all_metadata", return_value=fake_res):
            out = io.StringIO()
            call_command("sync_pagination_metadata", stdout=out)
            self.assertIn("Reconciliation completed successfully", out.getvalue())

    def test_playlist_total_songs_serialization(self):
        authed_client = APIClient()
        sid = make_test_session("admin-1", "a@b.com", "ADMIN")
        authed_client.credentials(HTTP_X_SESSION_ID=sid)

        fake_playlist = MagicMock()
        fake_playlist.id = "pl-123"
        fake_playlist.name = "Top Hits"
        fake_playlist.description = "Popular songs"
        fake_playlist.cover_image_key = "covers/tophits.jpg"
        fake_playlist.video_key = None
        fake_playlist.total_songs = 42
        fake_playlist.status = "ACTIVE"
        fake_playlist.created_at = None
        fake_playlist.updated_at = None

        with patch("catalog.views.get_object_or_404", return_value=fake_playlist), \
             patch("core.shortcuts.django_get_object_or_404", return_value=fake_playlist):
            res = authed_client.get("/admin/playlist/pl-123")
            self.assertEqual(res.status_code, 200)
            data = res.json()
            self.assertIn("totalSongs", data)
            self.assertEqual(data["totalSongs"], 42)


class RedesignCountsTests(SimpleTestCase):
    """Redesign ke liye naye counts: users list ki ginti aur artist serializer ke fields."""

    def test_user_activity_counts_groups_per_user_and_survives_missing_likes_table(self):
        from django.db import DatabaseError
        from accounts import views as account_views
        from catalog.models import UserPlaylist

        with patch.object(UserPlaylist, "objects") as mock_pl, \
             patch.object(Session, "objects") as mock_sess, \
             patch.object(account_views, "transaction") as mock_tx, \
             patch.object(account_views, "connection") as mock_conn:
            mock_pl.filter.return_value.values.return_value.annotate.return_value = [{"user_id": "u1", "c": 3}]
            mock_sess.filter.return_value.values.return_value.annotate.return_value = [{"user_id": "u2", "c": 1}]
            mock_tx.atomic.return_value.__enter__ = MagicMock()
            mock_tx.atomic.return_value.__exit__ = MagicMock(return_value=False)
            mock_conn.cursor.side_effect = DatabaseError("no such table: user_favourite_songs")

            counts = account_views._user_activity_counts(["u1", "u2"])

        self.assertEqual(counts["u1"], {"playlists": 3, "likes": 0, "devices": 0})
        self.assertEqual(counts["u2"], {"playlists": 0, "likes": 0, "devices": 1})
        self.assertEqual(account_views._user_activity_counts([]), {})

    def test_user_activity_counts_reads_likes(self):
        from accounts import views as account_views
        from catalog.models import UserPlaylist

        cursor = MagicMock()
        cursor.fetchall.return_value = [("u1", 6)]
        with patch.object(UserPlaylist, "objects") as mock_pl, \
             patch.object(Session, "objects") as mock_sess, \
             patch.object(account_views, "transaction") as mock_tx, \
             patch.object(account_views, "connection") as mock_conn:
            mock_pl.filter.return_value.values.return_value.annotate.return_value = []
            mock_sess.filter.return_value.values.return_value.annotate.return_value = []
            mock_tx.atomic.return_value.__enter__ = MagicMock()
            mock_tx.atomic.return_value.__exit__ = MagicMock(return_value=False)
            mock_conn.cursor.return_value.__enter__.return_value = cursor

            counts = account_views._user_activity_counts(["u1"])

        self.assertEqual(counts["u1"]["likes"], 6)

    def test_artist_serializer_exposes_counts(self):
        from catalog.serializers import ArtistSerializer

        artist = Artist(id="a1", name="Alka Yagnik", about="alka", cover_image_key="/x.jpg", status="ACTIVE")
        artist.followers_total = 6842150
        artist.songs_total = 56
        data = ArtistSerializer(artist).data
        self.assertEqual(data["followersCount"], 6842150)
        self.assertEqual(data["songCount"], 56)

        bare = Artist(id="a2", name="New", about="", cover_image_key="", status="ACTIVE")
        self.assertEqual(ArtistSerializer(bare).data["followersCount"], 0)


    def test_playlist_serializer_exposes_streams(self):
        from catalog.serializers import PlaylistSerializer

        pl = Playlist(id="p1", name="Road Trip", description="trip songs", cover_image_key="/c.jpg", status="ACTIVE")
        pl.streams_total = 85022
        self.assertEqual(PlaylistSerializer(pl).data["streams"], 85022)
        bare = Playlist(id="p2", name="Empty", description="", cover_image_key="", status="ACTIVE")
        self.assertEqual(PlaylistSerializer(bare).data["streams"], 0)


class RedesignEndpointTests(SimpleTestCase):
    """Redesign ke naye endpoints: genre chips ki ginti aur shorts summary."""

    def setUp(self):
        self.client = APIClient()
        self.client.credentials(HTTP_X_SESSION_ID=make_test_session("user_admin_123", "admin@example.com", "ADMIN"))

    def test_song_genre_counts(self):
        with patch.object(Song, "objects") as mock_song:
            chain = mock_song.filter.return_value.exclude.return_value.exclude.return_value
            chain.values.return_value.annotate.return_value.order_by.return_value.__getitem__.return_value = [
                {"genre": "Bollywood, Romantic", "count": 118},
                {"genre": "Bollywood", "count": 101},
            ]
            resp = self.client.get("/admin/song/genres?limit=2")
        self.assertEqual(resp.status_code, 200)
        self.assertEqual(resp.json()[0], {"genre": "Bollywood, Romantic", "count": 118})
        mock_song.filter.assert_called_with(status="ACTIVE")

    def test_shorts_summary(self):
        from catalog.models import Short, ShortReport

        with patch.object(Short, "objects") as mock_short, patch.object(ShortReport, "objects") as mock_rep:
            mock_short.exclude.return_value.aggregate.return_value = {
                "published": 4, "views": 1200, "listeners": 3, "official": 1,
            }
            mock_rep.filter.return_value.count.return_value = 2
            resp = self.client.get("/admin/shorts/summary")
        self.assertEqual(resp.status_code, 200)
        self.assertEqual(resp.json(), {
            "published": 4, "views": 1200, "openReports": 2, "listenerShorts": 3, "officialShorts": 1,
        })

    def test_shorts_summary_empty(self):
        from catalog.models import Short, ShortReport

        with patch.object(Short, "objects") as mock_short, patch.object(ShortReport, "objects") as mock_rep:
            mock_short.exclude.return_value.aggregate.return_value = {
                "published": 0, "views": None, "listeners": 0, "official": 0,
            }
            mock_rep.filter.return_value.count.return_value = 0
            resp = self.client.get("/admin/shorts/summary")
        self.assertEqual(resp.json()["views"], 0)
