import { Controller, Get } from '@nestjs/common';

@Controller('health')
export class HealthController {
  // Liveness check: "is the process up and serving HTTP?"
  // No service needed — there's no business logic here.
  // Kubernetes will call this in Sprint 8 (livenessProbe).
  @Get()
  check(): { ok: true } {
    return { ok: true };
  }
}
