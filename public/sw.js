// Service Worker for mapBH PWA
// Version: BUILD_TIMESTAMP (replaced during build)
//
// What it does:
//   - pages: always from the network; when offline, the app shell from the
//     cache (the app then renders the page itself), or the offline page
//   - styles, scripts and fonts: versioned URLs ("?v=") never change, so they
//     come from the cache first; other ones from the network first
//   - images on this site: from the cache first, keeping only small ones
//   - everything else, including map tiles, the CDN and downloads: left to
//     the browser

const CACHE_VERSION = 'BUILD_TIMESTAMP';
const CACHE_NAME = `mapbh-app-${CACHE_VERSION}`;
const RUNTIME_CACHE = `mapbh-runtime-${CACHE_VERSION}`;

// The same version is stamped onto the asset URLs in index.html
// (scripts/inject-sw-version.sh), so these are the exact URLs pages request.
const V = `?v=${CACHE_VERSION}`;

// Enough for the site to open and render its pages offline
const PRECACHE_ASSETS = [
  '/',
  '/en/',
  '/ar/',
  '/offline.html',
  '/css/bulma.min.css' + V,
  '/css/style.css' + V,
  '/fonts/fonts.css' + V,
  '/css/icons.css' + V,
  '/css/map-page.css' + V,
  '/css/modal-animation.css' + V,
  '/js/main.js' + V,
  '/js/sw-registration.js' + V,
  '/fonts/Comfortaa-latin-latin-ext.woff2',
  '/fonts/fa-solid-subset.woff2',
  '/fonts/fa-regular-subset.woff2',
  '/fonts/fa-brands-subset.woff2',
  '/icons/favicon.ico',
  '/icons/favicon-96x96.png',
  '/site.webmanifest'
];

// Images larger than this are not kept (the originals linked from articles
// run to several MB); at most this many are kept.
const IMAGE_MAX_BYTES = 600 * 1024;
const IMAGE_MAX_ENTRIES = 100;

// Install event - precache core assets
self.addEventListener('install', event => {
  console.log('[Service Worker] Installing...');

  event.waitUntil(
    caches.open(CACHE_NAME)
      .then(cache => {
        console.log('[Service Worker] Precaching core assets');
        // One by one, so that one failure does not stop the others.
        // "reload" skips the browser's HTTP cache, so a new version never
        // stores a copy left over from the previous one.
        return Promise.allSettled(
          PRECACHE_ASSETS.map(url =>
            cache.add(new Request(url, { cache: 'reload' })).catch(err =>
              console.warn(`[Service Worker] Failed to cache ${url}:`, err)
            )
          )
        );
      })
      .then(() => self.skipWaiting()) // Activate immediately
  );
});

// Activate event - delete every cache that is not this version's. This also
// removes "mapbh-tiles", which earlier versions kept indefinitely.
self.addEventListener('activate', event => {
  console.log('[Service Worker] Activating...');

  event.waitUntil(
    caches.keys().then(cacheNames => {
      return Promise.all(
        cacheNames.map(cacheName => {
          if (cacheName.startsWith('mapbh-') &&
              cacheName !== CACHE_NAME &&
              cacheName !== RUNTIME_CACHE) {
            console.log('[Service Worker] Deleting old cache:', cacheName);
            return caches.delete(cacheName);
          }
        })
      );
    }).then(() => {
      console.log('[Service Worker] Activated with version:', CACHE_VERSION);
      return self.clients.claim(); // Take control immediately
    })
  );
});

self.addEventListener('fetch', event => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  if (url.origin !== location.origin) return;

  if (request.mode === 'navigate') {
    event.respondWith(handleNavigationRequest(request));
  } else if (/\.(css|js|woff2?|ttf)$/.test(url.pathname)) {
    event.respondWith(url.searchParams.has('v')
      ? handleVersionedAsset(event)
      : handleUnversionedAsset(event));
  } else if (/\.(png|jpe?g|gif|svg|ico|webp)$/i.test(url.pathname)) {
    event.respondWith(handleImageRequest(event));
  }
  // Anything else goes to the network untouched.
});

// Pages: network first. The response is not cached: every page is the same
// app shell, which is precached.
async function handleNavigationRequest(request) {
  try {
    return await fetch(request);
  } catch (error) {
    return (await caches.match(request, { ignoreSearch: true })) ||
           (await caches.match('/')) ||
           (await caches.match('/offline.html')) ||
           Response.error();
  }
}

// Store a copy of a response without holding up the page, which gets the
// response as it arrives. waitUntil keeps the worker alive until it is stored.
function storeCopy(event, cacheName, response, afterwards) {
  const copy = response.clone();
  event.waitUntil(
    caches.open(cacheName)
      .then(cache => cache.put(event.request, copy).then(() => afterwards && afterwards(cache)))
      .catch(err => console.warn('[Service Worker] Could not cache', event.request.url, err))
  );
}

// Versioned asset: the URL changes whenever the content does.
async function handleVersionedAsset(event) {
  const cached = await caches.match(event.request);
  if (cached) return cached;

  const response = await fetch(event.request);
  if (response.ok) storeCopy(event, CACHE_NAME, response);
  return response;
}

// Unversioned asset (fonts; scripts in a development build): the browser's
// own HTTP cache decides freshness; the copy here is for offline use.
async function handleUnversionedAsset(event) {
  try {
    const response = await fetch(event.request);
    if (response.ok) storeCopy(event, CACHE_NAME, response);
    return response;
  } catch (error) {
    const cached = await caches.match(event.request);
    if (cached) return cached;
    throw error;
  }
}

// Images: cache first, keeping only small ones and only the most recent.
async function handleImageRequest(event) {
  const cached = await caches.match(event.request);
  if (cached) return cached;

  const response = await fetch(event.request);
  const size = parseInt(response.headers.get('content-length') || '', 10);
  if (response.ok && size > 0 && size <= IMAGE_MAX_BYTES) {
    storeCopy(event, RUNTIME_CACHE, response, cache => trimCache(cache, IMAGE_MAX_ENTRIES));
  }
  return response;
}

// Delete the oldest entries (keys come back in insertion order).
async function trimCache(cache, maxEntries) {
  const keys = await cache.keys();
  for (let i = 0; i < keys.length - maxEntries; i++) {
    await cache.delete(keys[i]);
  }
}

// Listen for skip waiting message
self.addEventListener('message', event => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});
