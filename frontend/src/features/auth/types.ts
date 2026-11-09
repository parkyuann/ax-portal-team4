export interface LoginValues { email: string; name: string }
export interface AuthDialog { title: string; body: string }
export interface Organization { id: string; name: string }
export type UserStatus = 'PENDING' | 'ACTIVE' | 'INACTIVE' | 'REJECTED';
export interface AuthUser {
  id: string;
  name: string;
  email: string;
  status: UserStatus;
  roles?: { id: string; role: string }[];
}
export interface Application {
  status: string;
  orgUnit?: Organization | null;
  requestedRole?: string;
  appliedAt?: string | null;
  reviewedAt?: string | null;
  rejectionReason?: string | null;
  version: number;
}
export interface AuthContext { user: AuthUser; application?: Application | null }
