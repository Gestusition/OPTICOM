// Browsers slow down the timers of a page in the background to one per minute, and a ring
// lasts for one minute. Timers of a worker go on.
setInterval(() => postMessage(null), 2000);
