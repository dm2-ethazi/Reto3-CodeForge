"""CSV de ida y vuelta."""

from __future__ import annotations

from collections.abc import Callable

from fastapi.testclient import TestClient


def test_exportacion_incluye_cabecera_y_filas(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
) -> None:
    crear_personaje(
        nombre="Albus Dumbledore",
        casa="Gryffindor",
        rol="Director",
        alias=["Dumbledore", "El director"],
    )

    respuesta = cliente.get("/api/v1/export/csv", headers=cabeceras_admin)

    assert respuesta.status_code == 200
    assert "text/csv" in respuesta.headers["content-type"]
    lineas = respuesta.text.splitlines()
    assert lineas[0].startswith("slug,nombre,casa,rol,anioNacimiento,alias")
    assert "albus-dumbledore" in lineas[1]
    assert "Dumbledore|El director" in lineas[1]


def test_exportacion_respeta_filtros(
    cliente: TestClient, cabeceras_admin: dict[str, str], crear_personaje: Callable[..., dict]
) -> None:
    crear_personaje(nombre="Harry Potter", casa="Gryffindor")
    crear_personaje(nombre="Draco Malfoy", casa="Slytherin")

    respuesta = cliente.get(
        "/api/v1/export/csv", params={"casa": "Slytherin"}, headers=cabeceras_admin
    )

    assert "draco-malfoy" in respuesta.text
    assert "harry-potter" not in respuesta.text


def test_exportacion_exige_rol_editor(
    cliente: TestClient, cabeceras_visitante: dict[str, str]
) -> None:
    assert cliente.get("/api/v1/export/csv").status_code == 401
    assert (
        cliente.get("/api/v1/export/csv", headers=cabeceras_visitante).status_code == 403
    )


def test_importacion_csv_crea_y_actualiza(
    cliente: TestClient,
    cabeceras_admin: dict[str, str],
    crear_personaje: Callable[..., dict],
) -> None:
    crear_personaje(nombre="Severus Snape", rol="Profesor de Pociones")
    contenido = (
        "slug,nombre,casa,rol,alias,varita_madera,varita_nucleo,varita_longitud_cm,"
        "latitud,longitud,nombre_lugar,fecha_nacimiento,lugar_nacimiento,"
        "pais_nacimiento,actualizado_en\r\n"
        "severus-snape,Severus Snape,Slytherin,Director,Snape|Sev,,, ,,,,1980-01-09,"
        "Spinner's End,Reino Unido,\r\n"
        "luna-lovegood,Luna Lovegood,Ravenclaw,Estudiante,Luna,,,,,,,,\r\n"
    )

    respuesta = cliente.post(
        "/api/v1/import/csv",
        files={"archivo": ("anuario.csv", contenido.encode("utf-8"), "text/csv")},
        headers=cabeceras_admin,
    )

    assert respuesta.status_code == 200
    resultado = respuesta.json()
    assert resultado["creados"] == 1
    assert resultado["actualizados"] == 1
    assert resultado["descartados"] == 0

    snape = cliente.get("/api/v1/characters", params={"q": "snape"}).json()["elementos"][0]
    detalle = cliente.get(f"/api/v1/characters/{snape['id']}").json()
    assert detalle["rol"] == "Director"
    assert detalle["fechaNacimiento"] == "1980-01-09"
    assert detalle["lugarNacimiento"] == "Spinner's End"
    assert detalle["paisNacimiento"] == "Reino Unido"
    assert "descripcion" not in detalle
    assert cliente.get("/api/v1/xml/characters/severus-snape").status_code == 200


def test_importacion_csv_descarta_filas_invalidas(
    cliente: TestClient, cabeceras_admin: dict[str, str]
) -> None:
    contenido = (
        "slug,nombre,casa,rol,alias,varita_madera,varita_nucleo,varita_longitud_cm,"
        "latitud,longitud,nombre_lugar,fecha_nacimiento,lugar_nacimiento,"
        "pais_nacimiento,actualizado_en\r\n"
        ",,,,,,,,,,,,,\r\n"
        "mal-coordenadas,Mal Coordenadas,Gryffindor,,, ,,,no,0,Ningún sitio,,\r\n"
    )

    respuesta = cliente.post(
        "/api/v1/import/csv",
        files={"archivo": ("roto.csv", contenido.encode("utf-8"), "text/csv")},
        headers=cabeceras_admin,
    )

    resultado = respuesta.json()
    assert resultado["creados"] == 0
    assert resultado["descartados"] == 2
    assert len(resultado["motivos"]) == 2


def test_importacion_csv_solo_admin(
    cliente: TestClient, cabeceras_auror: dict[str, str]
) -> None:
    respuesta = cliente.post(
        "/api/v1/import/csv",
        files={"archivo": ("a.csv", b"slug,nombre\r\n", "text/csv")},
        headers=cabeceras_auror,
    )

    assert respuesta.status_code == 403
