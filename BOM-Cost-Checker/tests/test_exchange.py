"""환율 가져오기 테스트 (실제 인터넷 없이 응답을 흉내 낸다)."""

import io
import json
import urllib.error
from datetime import date

import pytest

from bomcost import exchange


class FakeResponse(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False


def test_fetch_rate(monkeypatch):
    seen = {}

    def fake_urlopen(request, timeout):
        seen["url"] = request.full_url
        # 토요일을 물으면 금요일 환율이 온다
        body = {"amount": 1.0, "base": "USD", "date": "2014-01-10", "rates": {"KRW": 1062.4}}
        return FakeResponse(json.dumps(body).encode())

    monkeypatch.setattr(exchange.urllib.request, "urlopen", fake_urlopen)
    rate = exchange.fetch_rate("USD", date(2014, 1, 11))
    assert seen["url"] == "https://api.frankfurter.dev/v1/2014-01-11?base=USD&symbols=KRW"
    assert (rate.currency, rate.rate, rate.rate_date) == ("USD", 1062.4, date(2014, 1, 10))


def test_fetch_rate_offline(monkeypatch):
    def fake_urlopen(request, timeout):
        raise urllib.error.URLError("no network")

    monkeypatch.setattr(exchange.urllib.request, "urlopen", fake_urlopen)
    with pytest.raises(exchange.ExchangeRateError):
        exchange.fetch_rate("USD", date(2014, 1, 14))


def test_fetch_rate_bad_response(monkeypatch):
    monkeypatch.setattr(exchange.urllib.request, "urlopen",
                        lambda request, timeout: FakeResponse(b'{"message": "not found"}'))
    with pytest.raises(exchange.ExchangeRateError):
        exchange.fetch_rate("XXX", date(2014, 1, 14))


def test_fetch_series(monkeypatch):
    seen = {}

    def fake_urlopen(request, timeout):
        seen["url"] = request.full_url
        body = {"amount": 1.0, "base": "USD", "start_date": "2012-12-31", "end_date": "2013-01-03",
                "rates": {"2013-01-02": {"KRW": 1062.47}, "2012-12-31": {"KRW": 1065.81},
                          "2013-01-03": {"KRW": 1062.59}}}
        return FakeResponse(json.dumps(body).encode())

    monkeypatch.setattr(exchange.urllib.request, "urlopen", fake_urlopen)
    rows = exchange.fetch_series("USD", date(2013, 1, 1), date(2013, 1, 3))
    assert seen["url"] == "https://api.frankfurter.dev/v1/2013-01-01..2013-01-03?base=USD&symbols=KRW"
    assert rows == [(date(2012, 12, 31), 1065.81), (date(2013, 1, 2), 1062.47), (date(2013, 1, 3), 1062.59)]


def test_fetch_series_offline(monkeypatch):
    def fake_urlopen(request, timeout):
        raise urllib.error.URLError("no network")

    monkeypatch.setattr(exchange.urllib.request, "urlopen", fake_urlopen)
    with pytest.raises(exchange.ExchangeRateError):
        exchange.fetch_series("USD", date(2013, 1, 1), date(2013, 12, 31))
