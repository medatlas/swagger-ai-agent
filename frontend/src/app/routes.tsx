import { createBrowserRouter, Navigate } from 'react-router';
import { Layout } from './Layout';
import { RequireAdmin, RequireAuth } from './guards';
import { ChatPage } from '../features/chat/ChatPage';
import { ServicesPage } from '../features/admin/ServicesPage';
import { CapabilitiesPage } from '../features/admin/CapabilitiesPage';
import { NotFound } from '../components/NotFound';

export function createRouter() {
  return createBrowserRouter([
    {
      element: (
        <RequireAuth>
          <Layout />
        </RequireAuth>
      ),
      children: [
        { index: true, element: <Navigate to="/chat" replace /> },
        { path: 'chat', element: <ChatPage /> },
        { path: 'chat/:conversationId', element: <ChatPage /> },
        {
          path: 'admin',
          element: <RequireAdmin />,
          children: [
            { index: true, element: <Navigate to="/admin/capabilities" replace /> },
            { path: 'services', element: <ServicesPage /> },
            { path: 'capabilities', element: <CapabilitiesPage /> },
          ],
        },
        { path: '*', element: <NotFound /> },
      ],
    },
  ]);
}
