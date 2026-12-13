import { Injectable, OnDestroy, inject } from '@angular/core';
import { Client, IMessage } from '@stomp/stompjs';
import { BehaviorSubject } from 'rxjs';
import { AlertaSistema } from './livestock.service';
import { AuthService } from './auth.service';

@Injectable({ providedIn: 'root' })
export class AlertService implements OnDestroy {
  private readonly auth = inject(AuthService);
  readonly alerts = new BehaviorSubject<AlertaSistema[]>([]);
  readonly connected = new BehaviorSubject<boolean>(false);
  private readonly client = new Client({
    brokerURL: `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws-vetcontrol`,
    reconnectDelay: 3000,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000
  });

  constructor() {
    // El handshake no admite cabeceras: las credenciales viajan en el frame CONNECT.
    this.client.beforeConnect = () => {
      this.client.connectHeaders = { Authorization: this.auth.getAuthHeader() };
    };
    this.client.onConnect = () => {
      this.connected.next(true);
      const clinicaId = this.auth.user()?.clinicaId ?? 1;
      this.client.subscribe(`/topic/alertas/${clinicaId}`, (message: IMessage) => this.receive(message));
      this.client.subscribe(`/topic/ganaderia/${clinicaId}`, (message: IMessage) => this.receive(message));
    };
    this.client.onDisconnect = () => this.connected.next(false);
    this.client.onWebSocketClose = () => this.connected.next(false);
    this.client.onStompError = () => this.connected.next(false);
  }

  connect(): void {
    if (!this.client.active) {
      this.client.activate();
    }
  }

  setInitialAlerts(initial: AlertaSistema[]): void {
    this.merge(initial);
  }

  ngOnDestroy(): void {
    void this.client.deactivate();
  }

  private receive(message: IMessage): void {
    const alert = JSON.parse(message.body) as AlertaSistema;
    this.merge([alert]);
  }

  private merge(incoming: AlertaSistema[]): void {
    const map = new Map<number, AlertaSistema>();
    for (const alert of [...this.alerts.value, ...incoming]) {
      map.set(alert.id, alert);
    }
    this.alerts.next([...map.values()].sort((left, right) =>
      right.fechaProgramada.localeCompare(left.fechaProgramada)));
  }
}
