/* ============================================================
   Expense Tracker: Budget & Spend — small enhancements
   Line icons, and one entrance for the screen carousel.
   No looping motion, no glow, no parallax.
   ============================================================ */

'use strict';

document.addEventListener('DOMContentLoaded', () => {

  // Line icons, one set, one stroke weight (size and stroke set in CSS)
  if (window.lucide && typeof window.lucide.createIcons === 'function') {
    window.lucide.createIcons({
      attrs: {
        width: 18,
        height: 18,
        'stroke-width': 1.5,
        'aria-hidden': 'true'
      }
    });
  }

  // The screen carousel rises once when it opens
  const phoneMockup = document.querySelector('.phone-mockup');

  if (phoneMockup && window.matchMedia('(prefers-reduced-motion: no-preference)').matches) {
    const observer = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (!entry.isIntersecting) return;
        entry.target.animate(
          [
            { opacity: 0, transform: 'translateY(12px)' },
            { opacity: 1, transform: 'none' }
          ],
          { duration: 420, easing: 'cubic-bezier(0.2, 0.6, 0.2, 1)', fill: 'both' }
        );
        observer.unobserve(entry.target);
      });
    }, { threshold: 0.2 });

    observer.observe(phoneMockup);
  }
});
