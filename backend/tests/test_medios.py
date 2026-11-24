"""Medios: autorretrato, vídeo, servido con ETag/Range y validaciones."""

from __future__ import annotations

from collections.abc import Callable

from fastapi.testclient import TestClient


def _subir_autorretrato(
    cliente: TestClient,
    cabeceras: dict[str, str],
    personaje_id: str,
    contenido: bytes,
    content_type: str = "image/png",
):
    return cliente.post(
        f"/api/v1/personajes/{personaje_id}/autorretrato",
        files={"archivo": ("foto.png", contenido, content_type)},
        headers=cabeceras,
    )


def test_autorretrato_se_guarda_por_huella(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict], png: bytes
) -> None:
    personaje = crear_personaje(nombre="Luna Lovegood")

    respuesta = _subir_autorretrato(cliente, cabeceras_admin, personaje["id"], png)

    assert respuesta.status_code == 201
    referencia = respuesta.json()["medios"]["autorretrato"]
    assert referencia and referencia.startswith("/media/")
    sha = referencia.rsplit("/", 1)[1]

    binario = cliente.get(f"/api/v1/media/{sha}")
    assert binario.status_code == 200
    assert binario.headers["content-type"] == "image/jpeg"
    assert binario.headers["etag"] == f'"{sha}"'
    assert binario.headers["accept-ranges"] == "bytes"

    cache = cliente.get(f"/api/v1/media/{sha}", headers={"If-None-Match": f'"{sha}"'})
    assert cache.status_code == 304

    trozo = cliente.get(f"/api/v1/media/{sha}", headers={"Range": "bytes=0-9"})
    assert trozo.status_code == 206
    assert trozo.headers["content-range"].startswith("bytes 0-9/")
    assert len(trozo.content) == 10

    miniatura = cliente.get(f"/api/v1/media/{sha}/miniatura")
    assert miniatura.status_code == 200
    assert miniatura.headers["content-type"] == "image/jpeg"


def test_medio_inexistente(cliente: TestClient) -> None:
    respuesta = cliente.get("/api/v1/media/" + "0" * 64)

    assert respuesta.status_code == 404
    assert respuesta.json()["codigo"] == "NO_ENCONTRADO"


def test_imagen_demasiado_grande(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Nymphadora Tonks")

    respuesta = _subir_autorretrato(
        cliente, cabeceras_admin, personaje["id"], b"x" * (6 * 1024 * 1024)
    )

    assert respuesta.status_code == 413
    assert respuesta.json()["codigo"] == "MEDIO_DEMASIADO_GRANDE"


def test_mime_no_admitido(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict], png: bytes
) -> None:
    personaje = crear_personaje(nombre="Cho Chang")

    respuesta = _subir_autorretrato(
        cliente, cabeceras_admin, personaje["id"], png, "text/plain"
    )

    assert respuesta.status_code == 415
    assert respuesta.json()["codigo"] == "MEDIO_NO_VALIDO"


def test_imagen_corrupta(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Padma Patil")

    respuesta = _subir_autorretrato(
        cliente, cabeceras_admin, personaje["id"], b"no soy una imagen"
    )

    assert respuesta.status_code == 415
    assert respuesta.json()["codigo"] == "MEDIO_NO_VALIDO"


def test_autorretrato_de_personaje_inexistente(
    cliente: TestClient, cabeceras_admin: dict[str, str], png: bytes
) -> None:
    respuesta = _subir_autorretrato(
        cliente, cabeceras_admin, "00000000-0000-4000-8000-000000000000", png
    )

    assert respuesta.status_code == 404


def test_video_valido_con_duracion_real(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
    video_mp4: Callable[[int], bytes],
) -> None:
    personaje = crear_personaje(nombre="Cedric Diggory")

    respuesta = cliente.post(
        f"/api/v1/personajes/{personaje['id']}/video",
        files={"archivo": ("presentacion.mp4", video_mp4(2), "video/mp4")},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 201
    referencia = respuesta.json()["medios"]["video"]
    assert referencia and referencia.startswith("/media/")
    sha = referencia.rsplit("/", 1)[1]

    reproduccion = cliente.get(f"/api/v1/media/{sha}", headers={"Range": "bytes=0-99"})
    assert reproduccion.status_code == 206
    assert reproduccion.headers["content-type"] == "video/mp4"

    poster = cliente.get(f"/api/v1/media/{sha}/miniatura")
    assert poster.status_code == 200


def test_video_de_mas_de_un_minuto_se_rechaza(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
    video_mp4: Callable[[int], bytes],
) -> None:
    personaje = crear_personaje(nombre="Gregory Goyle")

    respuesta = cliente.post(
        f"/api/v1/personajes/{personaje['id']}/video",
        files={"archivo": ("largo.mp4", video_mp4(61), "video/mp4")},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 422
    assert respuesta.json()["codigo"] == "VIDEO_DEMASIADO_LARGO"


def test_video_demasiado_grande(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
    app,
) -> None:
    personaje = crear_personaje(nombre="Vincent Crabbe")
    ajustes = app.state.ajustes
    original = ajustes.video_max_bytes
    ajustes.video_max_bytes = 128
    try:
        respuesta = cliente.post(
            f"/api/v1/personajes/{personaje['id']}/video",
            files={"archivo": ("grande.mp4", b"x" * 1024, "video/mp4")},
            headers=cabeceras_admin,
        )
    finally:
        ajustes.video_max_bytes = original

    assert respuesta.status_code == 413
    assert respuesta.json()["codigo"] == "MEDIO_DEMASIADO_GRANDE"


def test_video_con_mime_incorrecto(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    personaje = crear_personaje(nombre="Filius Flitwick")

    respuesta = cliente.post(
        f"/api/v1/personajes/{personaje['id']}/video",
        files={"archivo": ("video.txt", b"texto", "text/plain")},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 415
    assert respuesta.json()["codigo"] == "MEDIO_NO_VALIDO"
