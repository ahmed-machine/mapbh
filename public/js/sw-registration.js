// Service Worker Registration for mapBH PWA
// Extracted from index.html for better organization

// Register service worker for PWA functionality
if ('serviceWorker' in navigator) {
  // Auto-reload when a new service worker takes control
  // On a first visit there is no controller yet. The service worker then takes
  // control of a page that was just loaded from the network, so there is
  // nothing stale to replace and no reason to reload.
  let hadController = !!navigator.serviceWorker.controller;
  let refreshing = false;
  navigator.serviceWorker.addEventListener('controllerchange', function() {
    if (!hadController) {
      hadController = true;
      return;
    }
    if (refreshing) return;
    refreshing = true;
    window.location.reload();
  });

  window.addEventListener('load', function() {
    navigator.serviceWorker.register('/sw.js', {
      scope: '/',
      // Force browser to check for SW updates by bypassing HTTP cache
      updateViaCache: 'none'
    })
    .then(function(registration) {
      console.log('SW registered: ', registration.scope);

      // Check for updates periodically (every hour)
      setInterval(function() {
        registration.update();
      }, 60 * 60 * 1000);

      // Check for updates on page load
      registration.update();

      // Check for updates
      registration.addEventListener('updatefound', function() {
        const newWorker = registration.installing;
        if (newWorker) {
          newWorker.addEventListener('statechange', function() {
            if (newWorker.state === 'installed' && navigator.serviceWorker.controller) {
              // New version available, tell it to activate immediately
              newWorker.postMessage({ type: 'SKIP_WAITING' });
            }
          });
        }
      });
    })
    .catch(function(registrationError) {
      console.log('SW registration failed: ', registrationError);
    });
  });
}

// Install prompt handling
let deferredPrompt;
let installButton;

window.addEventListener('beforeinstallprompt', function(e) {
  e.preventDefault();
  deferredPrompt = e;

  // Show install button
  showInstallButton();
});

window.addEventListener('appinstalled', function(evt) {
  console.log('App installed successfully');
  hideInstallButton();
  deferredPrompt = null;
});

function showInstallButton() {
  // Create install button if it doesn't exist
  if (!installButton) {
    // Styled by .install-button in style.css
    installButton = document.createElement('button');
    installButton.type = 'button';
    installButton.className = 'install-button';
    installButton.textContent = document.documentElement.lang === 'ar' ? '📱 ثبّت mapBH' : '📱 Install mapBH';

    installButton.addEventListener('click', function() {
      if (deferredPrompt) {
        deferredPrompt.prompt();
        deferredPrompt.userChoice.then(function(choiceResult) {
          if (choiceResult.outcome === 'accepted') {
            console.log('User accepted the install prompt');
          } else {
            console.log('User dismissed the install prompt');
          }
          deferredPrompt = null;
          hideInstallButton();
        });
      }
    });

    document.body.appendChild(installButton);
  }

  installButton.hidden = false;
}

function hideInstallButton() {
  if (installButton) {
    installButton.hidden = true;
  }
}
