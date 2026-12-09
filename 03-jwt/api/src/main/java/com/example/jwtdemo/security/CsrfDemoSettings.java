package com.example.jwtdemo.security;

import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.stereotype.Component;

import com.example.jwtdemo.config.AppProperties;

@Component
public class CsrfDemoSettings {

    private final AtomicBoolean cookieModeProtection;

    public CsrfDemoSettings(AppProperties props) {
        this.cookieModeProtection = new AtomicBoolean(props.csrf().cookieModeProtection());
    }

    public boolean isCookieModeProtection() {
        return cookieModeProtection.get();
    }

    public void setCookieModeProtection(boolean enabled) {
        cookieModeProtection.set(enabled);
    }
}
