package com.stay.provider;

public enum ProviderMode {
    MOCK,
    LITEAPI_SANDBOX;

    public StaySource source() {
        return this == MOCK ? StaySource.MOCK : StaySource.LITEAPI_SANDBOX;
    }
}
