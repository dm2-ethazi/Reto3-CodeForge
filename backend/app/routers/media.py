"""Servido de medios con caché y streaming.

``ETag`` igual a la huella (contenido inmutable) y ``Range`` para reproducir el
vídeo sin descargarlo entero. La miniatura se sirve aparte para las rejillas.
"""

from __future__ import annotations

from pathlib import Path

from fastapi import APIRouter, Depends, Request, Response
from fastapi.responses import FileResponse
from starlette import status

from app.contenedor import Contenedor
from app.core.errors import ApiError, no_encontrado
from app.deps import contenedor

router = APIRouter(prefix="/media", tags=["medios"])


def _resolver_rango(cabecera: str | None, tamano: int) -> tuple[int, int] | None:
    """Interpreta ``bytes=inicio-fin``; devuelve ``None`` si es inválido."""
    if not cabecera or not cabecera.startswith("bytes="):
        return None
    desde, _, hasta = cabecera.removeprefix("bytes=").partition("-")
    try:
        if desde:
            inicio = int(desde)
            fin = int(hasta) if hasta else tamano - 1
        else:  # sufijo: bytes=-N
            inicio = max(0, tamano - int(hasta))
            fin = tamano - 1
    except ValueError:
        return None
    fin = min(fin, tamano - 1)
    if inicio < 0 or inicio > fin:
        return None
    return inicio, fin


def _servir(ruta: Path, mime: str, etiqueta: str, peticion: Request) -> Response:
    """Sirve un fichero con ``ETag``, caché inmutable, 304 y peticiones parciales
    ``Range`` (206).
    """
    headers = {
        "ETag": etiqueta,
        "Accept-Ranges": "bytes",
        "Cache-Control": "public, max-age=31536000, immutable",
    }
    if peticion.headers.get("if-none-match") == etiqueta:
        return Response(status_code=status.HTTP_304_NOT_MODIFIED, headers=headers)

    tamano = ruta.stat().st_size
    rango = _resolver_rango(peticion.headers.get("range"), tamano)
    if rango is None:
        return FileResponse(ruta, media_type=mime, headers=headers)

    inicio, fin = rango
    with ruta.open("rb") as fichero:
        fichero.seek(inicio)
        trozo = fichero.read(fin - inicio + 1)
    headers["Content-Range"] = f"bytes {inicio}-{fin}/{tamano}"
    headers["Content-Length"] = str(len(trozo))
    return Response(
        content=trozo,
        status_code=status.HTTP_206_PARTIAL_CONTENT,
        media_type=mime,
        headers=headers,
    )


@router.get("/{sha256}", summary="Binario del medio (ETag y Range)")
def medio(sha256: str, peticion: Request, cont: Contenedor = Depends(contenedor)) -> Response:
    """``GET /media/{sha256}``: binario original de la imagen o del vídeo."""
    material = cont.medios.obtener(sha256)
    if material is None:
        raise no_encontrado(f"No existe el medio {sha256}.")
    ruta = cont.medios.ruta(material)
    if not ruta.exists():
        raise no_encontrado(f"El binario de {sha256} no está en el volumen.")
    return _servir(ruta, material.mime, f'"{sha256}"', peticion)


@router.get("/{sha256}/miniatura", summary="Miniatura o póster del medio")
def miniatura(sha256: str, peticion: Request, cont: Contenedor = Depends(contenedor)) -> Response:
    """``GET /media/{sha256}/miniatura``: miniatura de la imagen o póster del vídeo."""
    material = cont.medios.obtener(sha256)
    if material is None:
        raise no_encontrado(f"No existe el medio {sha256}.")
    ruta = cont.medios.ruta_miniatura(material)
    if ruta is None:
        raise ApiError("NO_ENCONTRADO", f"El medio {sha256} no tiene miniatura.", 404)
    return _servir(ruta, "image/jpeg", f'"{sha256}-min"', peticion)
