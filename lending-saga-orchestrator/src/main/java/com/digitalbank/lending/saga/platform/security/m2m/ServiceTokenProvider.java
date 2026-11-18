package com.digitalbank.lending.saga.platform.security.m2m;

public interface ServiceTokenProvider {

    ServiceToken getToken(ServiceTokenOperation operation);
}

