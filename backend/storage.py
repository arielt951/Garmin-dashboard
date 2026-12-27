import base64
import hashlib
import json
import logging
import os
import threading
import time
from pathlib import Path
from typing import Any, Dict, Optional

from cryptography.fernet import Fernet, InvalidToken

logger = logging.getLogger("garmin-dashboard.storage")


def _build_fernet() -> Fernet:
    raw_secret = os.getenv("TOKEN_ENCRYPTION_KEY", "").strip()
    if os.getenv("K_SERVICE"):
        if not raw_secret or len(raw_secret) < 16 or raw_secret == "change-me-to-a-long-random-secret":
            raise RuntimeError(
                "TOKEN_ENCRYPTION_KEY must be configured (>= 16 chars) on Cloud Run; refusing to start with fallback key."
            )
    elif not raw_secret:
        # Local development fallback only (never allowed on Cloud Run)
        raw_secret = os.getenv("DASHBOARD_API_KEY", "").strip() or "local-dev-insecure-fallback-key"
    digest = hashlib.sha256(raw_secret.encode("utf-8")).digest()
    return Fernet(base64.urlsafe_b64encode(digest))


def hash_session_token(session_token: str) -> str:
    return hashlib.sha256(session_token.encode("utf-8")).hexdigest()


class SessionStore:
    """Stores per-user encrypted Garmin OAuth tokens and cached dashboards.

    Uses Google Cloud Firestore automatically on Cloud Run (or when USE_FIRESTORE=true),
    with a local JSON fallback for local development.
    """

    def __init__(self) -> None:
        self._fernet = _build_fernet()
        self._lock = threading.Lock()
        self._use_firestore = (
            os.getenv("USE_FIRESTORE", "").lower() in ("1", "true", "yes")
            or bool(os.getenv("K_SERVICE"))
        )
        self._collection_name = os.getenv("FIRESTORE_COLLECTION", "garmin_dashboard_sessions")
        self._local_path = Path(
            os.getenv("LOCAL_SESSIONS_FILE", str(Path(__file__).parent / ".local_sessions.json"))
        )
        self._firestore_client = None

        if self._use_firestore:
            try:
                from google.cloud import firestore

                project = os.getenv("GOOGLE_CLOUD_PROJECT") or None
                database = os.getenv("FIRESTORE_DATABASE") or "(default)"
                self._firestore_client = firestore.Client(project=project, database=database)
                logger.info(
                    "SessionStore initialized with Firestore collection '%s'",
                    self._collection_name,
                )
            except Exception as exc:
                logger.exception("Failed to initialize Firestore, falling back to local file: %s", exc)
                self._use_firestore = False

    def encrypt_tokens(self, tokens_json_str: str) -> str:
        return self._fernet.encrypt(tokens_json_str.encode("utf-8")).decode("ascii")

    def decrypt_tokens(self, encrypted_str: str) -> Optional[str]:
        try:
            return self._fernet.decrypt(encrypted_str.encode("ascii")).decode("utf-8")
        except (InvalidToken, Exception) as exc:
            logger.warning("Failed to decrypt stored Garmin tokens: %s", exc)
            return None

    def _read_local_all(self) -> Dict[str, Any]:
        if not self._local_path.exists():
            return {}
        try:
            return json.loads(self._local_path.read_text(encoding="utf-8"))
        except Exception:
            return {}

    def _write_local_all(self, data: Dict[str, Any]) -> None:
        self._local_path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")

    def save_session(
        self,
        session_token: str,
        email: str,
        display_name: str,
        tokens_json_str: str,
        cached_dashboard: Optional[Dict[str, Any]] = None,
        cached_at: float = 0.0,
    ) -> None:
        doc_id = hash_session_token(session_token)
        record: Dict[str, Any] = {
            "email": email.strip().lower(),
            "display_name": display_name or "",
            "encrypted_tokens": self.encrypt_tokens(tokens_json_str),
            "cached_dashboard": cached_dashboard,
            "cached_at": float(cached_at),
            "updated_at": time.time(),
        }
        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).set(record)
            return

        with self._lock:
            all_data = self._read_local_all()
            all_data[doc_id] = record
            self._write_local_all(all_data)

    def get_session(self, session_token: str) -> Optional[Dict[str, Any]]:
        doc_id = hash_session_token(session_token)
        if self._use_firestore and self._firestore_client is not None:
            doc = self._firestore_client.collection(self._collection_name).document(doc_id).get()
            if not doc.exists:
                return None
            data = doc.to_dict() or {}
        else:
            with self._lock:
                data = self._read_local_all().get(doc_id)
            if not data:
                return None

        encrypted = data.get("encrypted_tokens")
        decrypted = self.decrypt_tokens(encrypted) if encrypted else None
        if not decrypted:
            return None
        return {**data, "tokens_json": decrypted}

    def update_tokens_and_cache(
        self,
        session_token: str,
        tokens_json_str: Optional[str],
        cached_dashboard: Dict[str, Any],
        cached_at: float,
    ) -> None:
        doc_id = hash_session_token(session_token)
        patch: Dict[str, Any] = {
            "cached_dashboard": cached_dashboard,
            "cached_at": float(cached_at),
            "updated_at": time.time(),
        }
        if tokens_json_str:
            patch["encrypted_tokens"] = self.encrypt_tokens(tokens_json_str)

        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).set(
                patch, merge=True
            )
            return

        with self._lock:
            all_data = self._read_local_all()
            if doc_id in all_data:
                all_data[doc_id].update(patch)
                self._write_local_all(all_data)

    def save_training_profile(
        self,
        session_token: str,
        profile: Dict[str, Any],
    ) -> None:
        doc_id = hash_session_token(session_token)
        patch: Dict[str, Any] = {
            "training_profile": profile,
            "cached_coach_plan": None,
            "coach_cached_at": 0.0,
            "updated_at": time.time(),
        }
        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).set(
                patch, merge=True
            )
            return

        with self._lock:
            all_data = self._read_local_all()
            if doc_id in all_data:
                all_data[doc_id].update(patch)
                self._write_local_all(all_data)

    def save_coach_plan(
        self,
        session_token: str,
        coach_plan: Dict[str, Any],
        generated_at: float,
        tokens_json_str: Optional[str] = None,
    ) -> None:
        doc_id = hash_session_token(session_token)
        patch: Dict[str, Any] = {
            "cached_coach_plan": coach_plan,
            "coach_cached_at": float(generated_at),
            "updated_at": time.time(),
        }
        if tokens_json_str:
            patch["encrypted_tokens"] = self.encrypt_tokens(tokens_json_str)

        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).set(
                patch, merge=True
            )
            return

        with self._lock:
            all_data = self._read_local_all()
            if doc_id in all_data:
                all_data[doc_id].update(patch)
                self._write_local_all(all_data)

    def save_cached_field(
        self,
        session_token: str,
        field_name: str,
        value: Any,
        tokens_json_str: Optional[str] = None,
    ) -> None:
        doc_id = hash_session_token(session_token)
        patch: Dict[str, Any] = {
            field_name: value,
            "updated_at": time.time(),
        }
        if tokens_json_str:
            patch["encrypted_tokens"] = self.encrypt_tokens(tokens_json_str)

        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).set(
                patch, merge=True
            )
            return

        with self._lock:
            all_data = self._read_local_all()
            if doc_id in all_data:
                all_data[doc_id].update(patch)
                self._write_local_all(all_data)

    def delete_session(self, session_token: str) -> None:
        doc_id = hash_session_token(session_token)
        if self._use_firestore and self._firestore_client is not None:
            self._firestore_client.collection(self._collection_name).document(doc_id).delete()
            return

        with self._lock:
            all_data = self._read_local_all()
            if doc_id in all_data:
                del all_data[doc_id]
                self._write_local_all(all_data)
