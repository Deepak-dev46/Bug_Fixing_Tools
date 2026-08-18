// src/pages/users/ChangePasswordPage.jsx
//
// Password changes are now handled by Keycloak, not our own API/DB.
// Clicking "Change Password" sends the user into Keycloak's
// UPDATE_PASSWORD required-action form (see src/keycloak/keycloak.js ->
// changePassword()), where Keycloak enforces the live realm passwordPolicy
// (length/complexity/history reuse-block) and stores the credential itself.
// Keycloak redirects back here afterwards with a fresh token.
 
import React, { useState } from 'react';
import { Box, Card, CardContent, Typography, Button, Alert } from '@mui/material';
import { Lock, ShieldOutlined } from '@mui/icons-material';
import { motion } from 'framer-motion';
import PageHeader from '../../components/common/PageHeader';
import { changePassword } from '../../keycloak/keycloak';
 
export default function ChangePasswordPage() {
  const [redirecting, setRedirecting] = useState(false);
  const [error, setError] = useState('');
 
  const handleChangePassword = () => {
    setError('');
    try {
      setRedirecting(true);
      // Send the user to Keycloak's own UPDATE_PASSWORD form. This
      // navigates away from the SPA - Keycloak redirects back to
      // window.location.origin + '/' once the password is changed.
      changePassword();
    } catch (err) {
      console.error('Failed to start Keycloak password change:', err);
      setError('Could not reach Keycloak to start the password change. Please try again.');
      setRedirecting(false);
    }
  };
 
  return (
    <Box sx={{ p: { xs: 2, md: 3 }, bgcolor: '#F4F5F9', minHeight: '100vh' }}>
      <PageHeader
        title="Change Password"
        subtitle="Update your account password"
        breadcrumbs={[
          { label: 'Dashboard', href: '/user/dashboard' },
          { label: 'Change Password' },
        ]}
      />
 
      <Box sx={{ maxWidth: 620, mx: 'auto' }}>
        <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.4 }}>
          <Card sx={{ borderRadius: 3, boxShadow: '0 2px 12px rgba(39,35,92,0.08)', border: '1px solid #F0F0F8' }}>
            <CardContent sx={{ p: 3 }}>
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, mb: 0.5 }}>
                <Box sx={{
                  width: 40, height: 40, borderRadius: 2,
                  background: 'linear-gradient(135deg,#27235C,#97247E)',
                  display: 'flex', alignItems: 'center', justifyContent: 'center',
                }}>
                  <Lock sx={{ color: '#fff', fontSize: 20 }} />
                </Box>
                <Typography variant="h6" fontWeight={700} color="#1B193F">Update Password</Typography>
              </Box>
 
              <Typography variant="body2" color="#6B7280" mb={3}>
                Your password is managed by Keycloak, our secure identity provider.
                You'll be asked for your current password, then your new one -
                Keycloak checks it against the organization's password policy
                (length, complexity, and reuse of recent passwords) before
                accepting it. You'll be signed back in automatically afterward.
              </Typography>
 
              {error && <Alert severity="error" sx={{ mb: 2, borderRadius: 2 }}>{error}</Alert>}
 
              <Box sx={{
                bgcolor: '#F8F8FC', borderRadius: 2, p: 2, mb: 3,
                display: 'flex', alignItems: 'flex-start', gap: 1.5,
              }}>
                <ShieldOutlined sx={{ color: '#97247E', fontSize: 20, mt: 0.25 }} />
                <Typography variant="caption" color="#6B7280">
                  You'll briefly leave this app to complete the change on
                  Keycloak's secure page, then land right back here.
                </Typography>
              </Box>
 
              <Button
                variant="contained" fullWidth size="large"
                onClick={handleChangePassword} disabled={redirecting}
                sx={{
                  borderRadius: 2, fontWeight: 700, py: 1.2,
                  background: 'linear-gradient(135deg,#27235C,#97247E)',
                  '&:hover': { background: 'linear-gradient(135deg,#1e1a4a,#7a1d66)' },
                  '&:disabled': { opacity: 0.6 },
                }}
              >
                {redirecting ? 'Redirecting to Keycloak...' : 'Change Password'}
              </Button>
            </CardContent>
          </Card>
        </motion.div>
      </Box>
    </Box>
  );
}
 