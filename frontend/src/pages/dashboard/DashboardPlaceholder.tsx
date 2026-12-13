import { useAuth } from '@/hooks/useAuth';
import { CustomerDashboardView } from '@/components/dashboard/CustomerDashboardView';

export function DashboardPlaceholder() {
  const { user } = useAuth();

  const dashboardUser = {
    name: user?.name || 'Customer',
    email: user?.email || '',
    role: user?.role || 'CUSTOMER',
    userId: user?.userId,
  };

  return <CustomerDashboardView user={dashboardUser} isPreview={false} />;
}
