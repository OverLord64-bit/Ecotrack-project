package com.ecotrack.report.service;

import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.core.IntervalFunction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.WebServiceTransportException;

@Configuration
public class MunicipalRetryConfiguration {

    @Bean
    public Retry municipalTransmissionRetry() {

        RetryConfig config = RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(
                        IntervalFunction.ofExponentialBackoff(
                                500L,
                                2.0,
                                1000L
                        )
                )
                .retryOnException(throwable ->
                        throwable instanceof WebServiceIOException
                        || throwable instanceof WebServiceTransportException
                )
                .build();

        return Retry.of("municipal-transmission", config);
    }
}