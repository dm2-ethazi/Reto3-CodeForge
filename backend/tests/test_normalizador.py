"""Reglas de normalización de PotterDB y dudas que se envían a revisión."""

from __future__ import annotations

from datetime import date
from typing import Any
from uuid import uuid4

import pytest
from app.modelos.dominio import Casa, MotivoRevision
from app.servicios.normalizador import normalizar, normalizar_varita


def registro(**atributos: Any) -> dict[str, Any]:
    base = {
        "name": "Albus Dumbledore",
        "house": "Gryffindor",
        "slug": "albus-dumbledore",
    }
    base.update(atributos)
    return {"id": str(uuid4()), "type": "character", "attributes": base}


def campos(resultado) -> dict[str, Any]:
    return {pendiente.campo: pendiente for pendiente in resultado.pendientes}


# --- Casa ----------------------------------------------------------------


def test_casa_desconocida_cae_en_sin_casa_y_pide_revision() -> None:
    resultado = normalizar(registro(house="Beauxbatons"))

    assert resultado.motivo is None
    assert resultado.personaje is not None
    assert resultado.personaje.casa is Casa.SIN_CASA
    pendiente = campos(resultado)["casa"]
    assert pendiente.motivo is MotivoRevision.DESCONOCIDO
    assert pendiente.valor_origen == "Beauxbatons"
    assert "Gryffindor" in pendiente.sugerencias


def test_casa_nula_cae_en_sin_casa_sin_avisar() -> None:
    resultado = normalizar(registro(house=None))

    assert resultado.personaje is not None
    assert resultado.personaje.casa is Casa.SIN_CASA
    assert resultado.pendientes == []


def test_casa_se_lee_sin_distinguir_mayusculas() -> None:
    resultado = normalizar(registro(house="ravenclaw"))

    assert resultado.personaje is not None
    assert resultado.personaje.casa is Casa.RAVENCLAW
    assert resultado.pendientes == []


# --- Nombre, alias y descripción -----------------------------------------


def test_nombre_largo_se_corta_y_avisa() -> None:
    resultado = normalizar(registro(name="A" * 90))

    assert resultado.personaje is not None
    assert len(resultado.personaje.nombre) == 80
    assert campos(resultado)["nombre"].motivo is MotivoRevision.SOBRE_LIMITE


def test_varios_alias_no_se_guardan_y_se_revisan_uno_a_uno() -> None:
    resultado = normalizar(
        registro(alias_names=["Dumbledore", "El director, Albus", " dumbledore "])
    )

    assert resultado.personaje is not None
    assert resultado.personaje.alias == []
    alias = [p for p in resultado.pendientes if p.campo == "alias"]
    assert [p.valor_origen for p in alias] == ["Dumbledore", "El director", "Albus"]
    assert {p.motivo for p in alias} == {MotivoRevision.AMBIGUO}


def test_un_solo_alias_se_guarda_sin_preguntar() -> None:
    resultado = normalizar(registro(alias_names=["El niño que vivió"]))

    assert resultado.personaje is not None
    assert resultado.personaje.alias == ["El niño que vivió"]
    assert resultado.pendientes == []


def test_muchos_alias_se_quedan_en_revision() -> None:
    resultado = normalizar(registro(alias_names=[f"Alumno {indice}" for indice in range(12)]))

    assert resultado.personaje is not None
    assert resultado.personaje.alias == []
    alias = [p for p in resultado.pendientes if p.campo == "alias"]
    assert len(alias) == 12
    assert {p.motivo for p in alias} == {MotivoRevision.AMBIGUO}


def test_alias_demasiado_largo_no_se_guarda_y_se_revisa() -> None:
    resultado = normalizar(registro(alias_names=["x" * 70]))

    assert resultado.personaje is not None
    assert resultado.personaje.alias == []
    pendiente = campos(resultado)["alias"]
    assert pendiente.motivo is MotivoRevision.SOBRE_LIMITE
    assert pendiente.valor_propuesto is None


# --- Perfil: especie, género, linaje, patronus y animago ------------------


def test_el_perfil_va_en_campos_separados() -> None:
    resultado = normalizar(
        registro(
            species="Humano",
            gender="male",
            blood_status="half-blood",
            patronus="Ciervo",
            animagus="Ciervo",
        )
    )

    assert resultado.personaje is not None
    assert resultado.personaje.especie == "Humano"
    assert resultado.personaje.genero == "Masculino"
    assert resultado.personaje.linaje == "Mestizo"
    assert resultado.personaje.patronus == "Ciervo"
    assert resultado.personaje.animagus == "Ciervo"
    assert resultado.pendientes == []


def test_especie_en_ingles_se_guarda_en_castellano() -> None:
    resultado = normalizar(registro(species="Human"))

    assert resultado.personaje is not None
    assert resultado.personaje.especie == "Humano"
    assert resultado.pendientes == []


def test_especie_desconocida_se_revisa() -> None:
    resultado = normalizar(registro(species="Acromantula"))

    assert resultado.personaje is not None
    assert resultado.personaje.especie is None
    assert "Humano" in campos(resultado)["especie"].sugerencias


def test_genero_desconocido_se_revisa() -> None:
    resultado = normalizar(registro(gender="otro"))

    assert resultado.personaje is not None
    assert resultado.personaje.genero is None
    pendiente = campos(resultado)["genero"]
    assert pendiente.motivo is MotivoRevision.AMBIGUO
    assert "Masculino" in pendiente.sugerencias


def test_linaje_desconocido_se_revisa() -> None:
    resultado = normalizar(registro(blood_status="medio gigante"))

    assert resultado.personaje is not None
    assert resultado.personaje.linaje is None
    assert campos(resultado)["linaje"].motivo is MotivoRevision.AMBIGUO


def test_dato_del_perfil_demasiado_largo_se_revisa() -> None:
    resultado = normalizar(registro(species="x" * 61))

    assert resultado.personaje is not None
    assert resultado.personaje.especie is None
    assert campos(resultado)["especie"].motivo is MotivoRevision.SOBRE_LIMITE


# --- Fecha y lugar de nacimiento ------------------------------------------


def test_nacimiento_separa_fecha_lugar_y_pais() -> None:
    resultado = normalizar(
        registro(born="31 July 1980, Godric's Hollow, West Country, England, Great Britain")
    )

    assert resultado.personaje is not None
    assert resultado.personaje.fecha_nacimiento == date(1980, 7, 31)
    assert resultado.personaje.anio_nacimiento == 1980
    assert resultado.personaje.lugar_nacimiento == "Godric's Hollow, West Country, England"
    assert resultado.personaje.pais_nacimiento == "Reino Unido"
    assert resultado.pendientes == []


def test_pais_desconocido_va_a_revision_y_el_lugar_se_conserva() -> None:
    resultado = normalizar(registro(born="3 June 1926, Aldea Perdida, Narnia"))

    assert resultado.personaje is not None
    assert resultado.personaje.fecha_nacimiento == date(1926, 6, 3)
    assert resultado.personaje.lugar_nacimiento == "Aldea Perdida, Narnia"
    assert resultado.personaje.pais_nacimiento is None
    assert campos(resultado)["paisNacimiento"].motivo is MotivoRevision.AMBIGUO


def test_nacimiento_sin_lugar_no_inventa_pais() -> None:
    resultado = normalizar(registro(born="31 July 1980"))

    assert resultado.personaje is not None
    assert resultado.personaje.lugar_nacimiento is None
    assert resultado.personaje.pais_nacimiento is None
    assert resultado.pendientes == []


# --- Año de nacimiento ----------------------------------------------------


def test_anio_sale_del_texto_libre() -> None:
    resultado = normalizar(registro(born="31 July 1980"))

    assert resultado.personaje is not None
    assert resultado.personaje.anio_nacimiento == 1980
    assert resultado.pendientes == []


def test_anio_aproximado_va_a_revision() -> None:
    resultado = normalizar(registro(born="c. 1926"))

    assert resultado.personaje is not None
    assert resultado.personaje.anio_nacimiento is None
    pendiente = campos(resultado)["anioNacimiento"]
    assert pendiente.motivo is MotivoRevision.APROXIMADO
    assert pendiente.valor_propuesto == "1926"


def test_dos_anios_en_el_mismo_campo_son_ambiguos() -> None:
    resultado = normalizar(registro(born="born 1926, died 1997"))

    assert resultado.personaje is not None
    assert resultado.personaje.anio_nacimiento is None
    assert campos(resultado)["anioNacimiento"].motivo is MotivoRevision.AMBIGUO


def test_anio_fuera_de_rango() -> None:
    resultado = normalizar(registro(born="2099"))

    assert resultado.personaje is not None
    assert resultado.personaje.anio_nacimiento is None
    assert campos(resultado)["anioNacimiento"].motivo is MotivoRevision.FUERA_DE_RANGO


def test_sin_anio_no_hay_aviso() -> None:
    resultado = normalizar(registro(born="fecha desconocida"))

    assert resultado.personaje is not None
    assert resultado.personaje.anio_nacimiento is None
    assert resultado.pendientes == []


# --- Rol ------------------------------------------------------------------


@pytest.mark.parametrize(
    ("cargo", "esperado"),
    [
        ("Student", "Estudiante"),
        ("Professor of Potions", "Profesor"),
        ("Hogwarts groundskeeper", "Personal"),
    ],
)
def test_rol_sale_del_cargo(cargo: str, esperado: str) -> None:
    resultado = normalizar(registro(jobs=[cargo]))

    assert resultado.personaje is not None
    assert resultado.personaje.rol == esperado
    assert resultado.pendientes == []


def test_dos_categorias_de_rol_son_ambiguas() -> None:
    resultado = normalizar(registro(jobs=["Student", "Professor"]))

    assert resultado.personaje is not None
    assert resultado.personaje.rol == "Estudiante"
    assert campos(resultado)["rol"].motivo is MotivoRevision.AMBIGUO


def test_rol_desconocido_se_guarda_y_se_revisa() -> None:
    resultado = normalizar(registro(jobs=["Magizoólogo"]))

    assert resultado.personaje is not None
    assert resultado.personaje.rol == "Magizoólogo"
    assert campos(resultado)["rol"].motivo is MotivoRevision.DESCONOCIDO


# --- Varita ---------------------------------------------------------------


def test_varita_sin_datos_utiles_es_nula() -> None:
    assert normalizar_varita([{"wood": "", "core": "", "length": ""}]) is None
    assert normalizar_varita("no es una lista") is None
    assert normalizar_varita([]) is None


@pytest.mark.parametrize(
    ("valor", "esperado"),
    [
        ("9½", 9.5),
        ("9 ½", 9.5),
        ("9,5", 9.5),
        ("38 cm", 38.0),
        (10, 10.0),
        (None, None),
    ],
)
def test_longitudes_admitidas(valor: Any, esperado: float | None) -> None:
    varita = normalizar_varita([{"wood": "Roble", "core": "Unicornio", "length": valor}])

    assert varita is not None
    assert varita.longitud_cm == esperado


def test_longitud_fuera_de_rango_va_a_revision() -> None:
    resultado = normalizar(
        registro(wands=[{"wood": "Sauco", "core": "Pluma de fénix", "length": "90"}])
    )

    assert resultado.personaje is not None
    assert resultado.personaje.varita is not None
    assert resultado.personaje.varita.longitud_cm is None
    assert campos(resultado)["varitaLongitudCm"].motivo is MotivoRevision.FUERA_DE_RANGO


def test_longitud_sin_numero_va_a_revision() -> None:
    resultado = normalizar(registro(wands=[{"wood": "Sauco", "length": "larga"}]))

    assert resultado.personaje is not None
    assert campos(resultado)["varitaLongitudCm"].motivo is MotivoRevision.FORMATO


def test_madera_y_nucleo_se_cortan_a_su_limite() -> None:
    resultado = normalizar(
        registro(wands=[{"wood": "w" * 50, "core": "c" * 70, "length": "30"}])
    )

    assert resultado.personaje is not None
    assert resultado.personaje.varita is not None
    assert len(resultado.personaje.varita.madera or "") == 40
    assert len(resultado.personaje.varita.nucleo or "") == 60
    assert campos(resultado)["varitaMadera"].motivo is MotivoRevision.SOBRE_LIMITE
    assert campos(resultado)["varitaNucleo"].motivo is MotivoRevision.SOBRE_LIMITE


# --- Origen y descartes ---------------------------------------------------


def test_origen_id_se_conserva() -> None:
    identificador = uuid4()
    resultado = normalizar({**registro(), "id": str(identificador)})

    assert resultado.personaje is not None
    assert resultado.personaje.origen_id == identificador
    assert resultado.pendientes == []


def test_origen_id_invalido_va_a_revision() -> None:
    resultado = normalizar({**registro(), "id": "no-es-uuid"})

    assert resultado.personaje is not None
    assert resultado.personaje.origen_id is None
    assert campos(resultado)["origenId"].motivo is MotivoRevision.FORMATO


def test_sin_atributos_suficientes_se_descarta() -> None:
    assert normalizar({"id": "x"}).motivo == "registro sin atributos"
    assert normalizar({"attributes": {"name": "   "}}).motivo == "sin nombre"
    assert normalizar({"attributes": {"name": "x"}}).motivo == "sin nombre"
    assert normalizar("texto").motivo == "registro no es un objeto"


def test_slug_se_deriva_del_nombre_si_falta() -> None:
    resultado = normalizar(registro(slug=None, name="Nymphadora Tonks"))

    assert resultado.personaje is not None
    assert resultado.personaje.slug == "nymphadora-tonks"


def test_el_registro_original_se_conserva() -> None:
    original = registro(house="Ravenclaw")
    resultado = normalizar(original)

    assert resultado.personaje is not None
    assert resultado.personaje.datos_origen["attributes"]["house"] == "Ravenclaw"


def test_los_pendientes_apuntan_a_la_ficha() -> None:
    resultado = normalizar(registro(house="Beauxbatons"))

    assert resultado.personaje is not None
    assert all(p.personaje_id == resultado.personaje.id for p in resultado.pendientes)
