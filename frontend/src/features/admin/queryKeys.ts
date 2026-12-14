export const servicesKey = ['services'] as const;
export const capabilitiesKey = ['capabilities'] as const;
export const ingestionRunsKey = (serviceId: string) => ['ingestions', serviceId] as const;
export const capabilityVersionsKey = (id: string) => ['capability-versions', id] as const;
