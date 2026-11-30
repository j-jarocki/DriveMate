import asyncio
import logging
import os
import secrets
from typing import Optional

import httpx
from dotenv import load_dotenv
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from starlette.concurrency import run_in_threadpool

load_dotenv()

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("drivemate")

APP_NAME = "DriveMate AI Backend"
AI_PROVIDER = os.getenv("AI_PROVIDER", "gemini").strip().lower()
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "").strip()
GEMINI_MODEL = os.getenv("GEMINI_MODEL", "gemini-3.8-flash").strip()

OLLAMA_BASE_URL = os.getenv(
    "OLLAMA_BASE_URL", "http://127.0.0.1:11434"
).rstrip("/")
OLLAMA_MODEL = os.getenv("OLLAMA_MODEL", "").strip()

DRIVEMATE_API_KEY = os.getenv("DRIVEMATE_API_KEY", "").strip()

app = FastAPI(
    title=APP_NAME,
    version="0.1.0",
    description="Backend AI aplikacji DriveMate",
)


class AskRequest(BaseModel):
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    question: str = Field(default="", max_length=500)
    hours: int = Field(default=3, ge=1, le=12)


class RoadWarning(BaseModel):
    code: str
    severity: str
    hour_offset: int
    message: str
    advice: str


class AskResponse(BaseModel):
    answer: str
    warnings: list[RoadWarning]
    source: str
    weather_ok: bool


def check_api_key(provided: Optional[str]) -> None:
    if DRIVEMATE_API_KEY:
        if not provided or not secrets.compare_digest(
            provided, DRIVEMATE_API_KEY
        ):
            raise HTTPException(
                status_code=401,
                detail="Nieprawidłowy klucz API",
            )


def weather_description(code: int) -> str:
    descriptions = {
        0: "bezchmurnie",
        1: "przeważnie bezchmurnie",
        2: "częściowe zachmurzenie",
        3: "pochmurno",
        45: "mgła",
        48: "mgła osadzająca szadź",
        51: "lekka mżawka",
        53: "umiarkowana mżawka",
        55: "intensywna mżawka",
        61: "lekki deszcz",
        63: "umiarkowany deszcz",
        65: "intensywny deszcz",
        71: "lekki śnieg",
        73: "umiarkowany śnieg",
        75: "intensywny śnieg",
        80: "przelotne opady deszczu",
        81: "silniejsze przelotne opady",
        82: "gwałtowne opady",
        85: "przelotne opady śniegu",
        86: "intensywne przelotne opady śniegu",
        95: "burza",
        96: "burza z gradem",
        99: "silna burza z gradem",
    }
    return descriptions.get(code, "warunki zmienne")


async def get_weather(latitude: float, longitude: float, hours: int):
    url = "https://api.open-meteo.com/v1/forecast"

    params = {
        "latitude": latitude,
        "longitude": longitude,
        "hourly": (
            "temperature_2m,"
            "precipitation_probability,"
            "precipitation,"
            "wind_speed_10m,"
            "weather_code,"
            "visibility"
        ),
        "forecast_days": 2,
        "timezone": "auto",
    }

    async with httpx.AsyncClient(timeout=15.0) as client:
        response = await client.get(url, params=params)
        response.raise_for_status()
        data = response.json()

    hourly = data.get("hourly", {})
    times = hourly.get("time", [])

    if not times:
        raise ValueError("Open-Meteo nie zwróciło prognozy godzinowej")

    forecast = []

    for i in range(min(hours, len(times))):
        forecast.append({
            "time": times[i],
            "temperature": hourly["temperature_2m"][i],
            "rain_probability": hourly["precipitation_probability"][i],
            "precipitation": hourly["precipitation"][i],
            "wind_speed": hourly["wind_speed_10m"][i],
            "weather_code": hourly["weather_code"][i],
            "visibility": hourly["visibility"][i],
        })

    return forecast


def create_warnings(forecast: list[dict]) -> list[RoadWarning]:
    warnings = []

    for index, hour in enumerate(forecast):
        rain = hour.get("rain_probability") or 0
        wind = hour.get("wind_speed") or 0
        temperature = hour.get("temperature")
        visibility = hour.get("visibility")
        code = hour.get("weather_code") or 0

        if rain >= 70:
            warnings.append(RoadWarning(
                code="HIGH_RAIN",
                severity="high" if rain >= 85 else "medium",
                hour_offset=index,
                message=f"Wysokie prawdopodobieństwo opadów: {rain}%",
                advice="Zwiększ odstęp od poprzedzającego pojazdu i unikaj gwałtownych manewrów.",
            ))

        if wind >= 50:
            warnings.append(RoadWarning(
                code="STRONG_WIND",
                severity="high",
                hour_offset=index,
                message=f"Silny wiatr: {wind} km/h",
                advice="Uważaj na boczne podmuchy, szczególnie na otwartych odcinkach drogi.",
            ))

        if temperature is not None and temperature <= 1:
            warnings.append(RoadWarning(
                code="LOW_TEMPERATURE",
                severity="high" if temperature <= -2 else "medium",
                hour_offset=index,
                message=f"Niska temperatura: {temperature}°C",
                advice="Zachowaj ostrożność z uwagi na możliwość śliskiej nawierzchni.",
            ))

        if temperature is not None and temperature >= 30:
            warnings.append(RoadWarning(
                code="HIGH_TEMPERATURE",
                severity="medium",
                hour_offset=index,
                message=f"Wysoka temperatura: {temperature}°C",
                advice="Zwróć uwagę na temperaturę w samochodzie i stan opon.",
            ))

        if visibility is not None and visibility < 1000:
            warnings.append(RoadWarning(
                code="LOW_VISIBILITY",
                severity="high",
                hour_offset=index,
                message=f"Bardzo ograniczona widoczność: {visibility} m",
                advice="Ogranicz prędkość i zwiększ odstęp.",
            ))

        if code in (95, 96, 99):
            warnings.append(RoadWarning(
                code="THUNDERSTORM",
                severity="high",
                hour_offset=index,
                message="Prognozowana burza",
                advice="Jeśli to możliwe, unikaj podróży podczas burzy.",
            ))

    return warnings[:20]


def build_prompt(question: str, forecast: list[dict],
                 warnings: list[RoadWarning]) -> str:
    weather_text = []

    for hour in forecast:
        weather_text.append(
            f"{hour['time']}: "
            f"{weather_description(hour['weather_code'])}, "
            f"temperatura {hour['temperature']}°C, "
            f"opady {hour['precipitation']} mm, "
            f"prawdopodobieństwo opadów {hour['rain_probability']}%, "
            f"wiatr {hour['wind_speed']} km/h, "
            f"widoczność {hour['visibility']} m."
        )

    warning_text = [
        f"{w.message}. Zalecenie: {w.advice}"
        for w in warnings
    ]

    return f"""
Jesteś asystentem pogodowym aplikacji DriveMate.
Odpowiadasz po polsku.

Twoim zadaniem jest pomagać kierowcy ocenić warunki drogowe
na podstawie przekazanej prognozy pogody.

Nie wymyślaj danych pogodowych ani warunków drogowych.
Nie twierdź, że znasz rzeczywisty stan nawierzchni.
Rozróżniaj prognozę od potwierdzonych faktów.
Dawaj konkretne, krótkie i praktyczne zalecenia.
Nie strasz użytkownika bez uzasadnienia.

PROGNOZA GODZINOWA:
{chr(10).join(weather_text)}

WYKRYTE OSTRZEŻENIA:
{chr(10).join(warning_text) if warning_text else "Nie wykryto istotnych zagrożeń w prognozie."}

PYTANIE KIEROWCY:
{question if question.strip() else "Oceń warunki pogodowe do jazdy samochodem."}

Przygotuj odpowiedź zawierającą:
1. Krótką ocenę warunków.
2. Najważniejsze zagrożenia.
3. Konkretne zalecenia dla kierowcy.
4. Informację, jeśli prognoza nie wskazuje istotnych zagrożeń.

Pisz zwięźle i po polsku.
""".strip()


def ask_gemini(prompt: str) -> str:
    if not GEMINI_API_KEY:
        raise RuntimeError("Brak GEMINI_API_KEY w konfiguracji serwera")

    from google import genai

    client = genai.Client(api_key=GEMINI_API_KEY)

    response = client.models.generate_content(
        model=GEMINI_MODEL,
        contents=prompt,
    )

    answer = response.text

    if not answer:
        raise RuntimeError("Gemini zwróciło pustą odpowiedź")

    return answer.strip()


def ask_ollama(prompt: str) -> str:
    if not OLLAMA_MODEL:
        raise RuntimeError("Brak OLLAMA_MODEL w konfiguracji serwera")

    payload = {
        "model": OLLAMA_MODEL,
        "messages": [
            {
                "role": "system",
                "content": "Jesteś polskim asystentem pogodowym DriveMate.",
            },
            {
                "role": "user",
                "content": prompt,
            },
        ],
        "stream": False,
        "options": {
            "temperature": 0.4,
        },
    }

    with httpx.Client(timeout=120.0) as client:
        response = client.post(
            f"{OLLAMA_BASE_URL}/api/chat",
            json=payload,
        )
        response.raise_for_status()
        data = response.json()

    answer = data.get("message", {}).get("content", "")

    if not answer:
        raise RuntimeError("Ollama zwróciła pustą odpowiedź")

    return answer.strip()


async def generate_answer(prompt: str) -> tuple[str, str]:
    if AI_PROVIDER == "gemini":
        answer = await run_in_threadpool(ask_gemini, prompt)
        return answer, "gemini"

    if AI_PROVIDER == "ollama":
        answer = await run_in_threadpool(ask_ollama, prompt)
        return answer, "ollama"

    raise HTTPException(
        status_code=500,
        detail="Nieznany AI_PROVIDER. Użyj gemini albo ollama.",
    )


@app.get("/")
async def root():
    return {
        "name": APP_NAME,
        "status": "running",
        "version": "0.1.0",
    }


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "provider": AI_PROVIDER,
        "gemini_model": GEMINI_MODEL if AI_PROVIDER == "gemini" else None,
        "ollama_model": OLLAMA_MODEL if AI_PROVIDER == "ollama" else None,
    }


@app.post("/ask", response_model=AskResponse)
async def ask(
    request: AskRequest,
    x_api_key: Optional[str] = Header(default=None, alias="X-API-Key"),
):
    check_api_key(x_api_key)

    try:
        forecast = await get_weather(
            request.latitude,
            request.longitude,
            request.hours,
        )
        weather_ok = True
    except Exception:
        logger.exception("Nie udało się pobrać prognozy Open-Meteo")
        forecast = []
        weather_ok = False

    warnings = create_warnings(forecast) if forecast else []

    if not weather_ok:
        prompt = (
            "Jesteś asystentem DriveMate. Odpowiadaj po polsku. "
            "Nie masz dostępu do aktualnej prognozy pogody. "
            "Nie wymyślaj warunków atmosferycznych. "
            "Poinformuj użytkownika o braku prognozy i poproś o ponowienie próby. "
            f"Pytanie użytkownika: {request.question}"
        )
    else:
        prompt = build_prompt(request.question, forecast, warnings)

    try:
        answer, source = await generate_answer(prompt)
    except HTTPException:
        raise
    except Exception as exc:
        logger.exception("Błąd dostawcy AI")
        raise HTTPException(
            status_code=502,
            detail=f"Błąd dostawcy AI ({AI_PROVIDER}). Sprawdź konfigurację serwera.",
        ) from exc

    return AskResponse(
        answer=answer,
        warnings=warnings,
        source=source,
        weather_ok=weather_ok,
    )
