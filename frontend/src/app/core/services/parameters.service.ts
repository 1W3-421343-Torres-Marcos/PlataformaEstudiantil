import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ParameterHistoryView,
  ParameterView,
  UpdateParameterRequest
} from '../models/iam.models';

@Injectable({ providedIn: 'root' })
export class ParametersService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = '/api/v1/iam';

  listParameters(): Observable<ParameterView[]> {
    return this.http.get<ParameterView[]>(`${this.baseUrl}/parameters`);
  }

  updateParameter(code: string, value: unknown): Observable<ParameterView> {
    const body: UpdateParameterRequest = { value };
    return this.http.put<ParameterView>(`${this.baseUrl}/admin/parameters/${code}`, body);
  }

  getHistory(code: string): Observable<ParameterHistoryView[]> {
    return this.http.get<ParameterHistoryView[]>(
      `${this.baseUrl}/admin/parameters/${code}/history`
    );
  }
}
