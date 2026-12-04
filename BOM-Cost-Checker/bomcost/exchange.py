"""날짜별 환율 가져오기.

Frankfurter API(https://frankfurter.dev, 유럽중앙은행 기준 환율, API 키 없음)에서
해당 날짜의 환율을 받아온다. 주말·휴일이면 그 전 영업일 환율이 오고, 실제 환율 날짜도 함께 돌려준다.
인터넷이 안 되면 ExchangeRateError를 낸다.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass
from datetime import date
from typing import Callable

API_URL = "https://api.frankfurter.dev/v1/{day}?base={currency}&symbols=KRW"
SOURCE = "Frankfurter (ECB)"
TIMEOUT_SECONDS = 10


class ExchangeRateError(Exception):
    """환율을 받아오지 못함 (인터넷 연결 없음, 서비스 오류, 지원하지 않는 통화 등)."""


@dataclass
class ExchangeRate:
    currency: str  # 예: 'USD'
    rate: float  # 1 단위 = rate 원
    rate_date: date  # 실제 환율 날짜 (주말·휴일이면 전 영업일)
    source: str = SOURCE


RateFetcher = Callable[[str, date], ExchangeRate]


def fetch_rate(currency: str, day: date) -> ExchangeRate:
    """currency → 원화 환율을 받아온다."""
    url = API_URL.format(day=day.isoformat(), currency=currency)
    request = urllib.request.Request(url, headers={"User-Agent": "bomcost"})
    try:
        with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
            data = json.load(response)
    except (urllib.error.URLError, OSError, ValueError) as exc:
        raise ExchangeRateError(f"{currency} 환율을 받아오지 못함 ({day}): {exc}") from exc
    try:
        return ExchangeRate(
            currency=currency,
            rate=float(data["rates"]["KRW"]),
            rate_date=date.fromisoformat(data["date"]),
        )
    except (KeyError, TypeError, ValueError) as exc:
        raise ExchangeRateError(f"{currency} 환율 응답을 이해할 수 없음 ({day}): {data}") from exc
