import { httpResource } from '@angular/common/http';
import { Service } from '@angular/core';
import { Paged, PageRequest } from '../../shared/paged';
import { AuditEntryResponse } from './models';

// The only place of the web app that knows the URL of the audit log. The read is an httpResource, so
// the page gets loading, error and value as signals and reads again when the page asked for changes;
// it must be called where inject() works, such as a component's field initializers
@Service()
export class AuditApi {
  // For the administrator only: the API answers 403 to anyone else. Newest first, as the API sends it
  entries(page: () => PageRequest) {
    return httpResource<Paged<AuditEntryResponse>>(() => ({
      url: '/api/audit-log',
      params: { page: page().page, size: page().size },
    }));
  }
}
