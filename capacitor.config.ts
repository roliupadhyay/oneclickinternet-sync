import { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.oneclick.adminsync',
  appName: 'OneClickInternet Sync',
  webDir: 'dist',
  server: {
    androidScheme: 'https'
  }
};

export default config;
