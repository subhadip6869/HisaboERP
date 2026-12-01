package app.vercel.originsd.hisaboerp.features.company.domain;

import app.vercel.originsd.hisaboerp.core.events.DomainEvent;

/**
 * Published on EventBus whenever the active company is opened, switched, or shut.
 */
public record ActiveCompanyChangedEvent(CompanyProfile activeCompany) implements DomainEvent {
}
