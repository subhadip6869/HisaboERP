package app.vercel.originsd.hisaboerp.features.company.domain;

import app.vercel.originsd.hisaboerp.core.events.DomainEvent;

/**
 * Published on {@link app.vercel.originsd.hisaboerp.core.events.EventBus} whenever F11 Company Features
 * are saved so all open UI shells and screens react immediately without restarting.
 */
public record CompanyFeaturesChangedEvent(CompanyFeatures features) implements DomainEvent {
}
