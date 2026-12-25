import React, { useEffect } from 'react';

interface SeoHeadProps {
  title?: string;
  description?: string;
  keywords?: string;
}

export const SeoHead: React.FC<SeoHeadProps> = ({
  title = 'Dhanvarya — Financial & Expense Management',
  description = 'Capture receipts, extract financial totals and tax breakdowns, track GST, and export accounting-ready reports.',
  keywords = 'receipt management, expense tracker, India GST calculator, accounting expenses, invoice scanner, Dhanvarya',
}) => {
  useEffect(() => {
    document.title = title;

    let metaDesc = document.querySelector('meta[name="description"]');
    if (!metaDesc) {
      metaDesc = document.createElement('meta');
      metaDesc.setAttribute('name', 'description');
      document.head.appendChild(metaDesc);
    }
    metaDesc.setAttribute('content', description);

    let metaKeywords = document.querySelector('meta[name="keywords"]');
    if (!metaKeywords) {
      metaKeywords = document.createElement('meta');
      metaKeywords.setAttribute('name', 'keywords');
      document.head.appendChild(metaKeywords);
    }
    metaKeywords.setAttribute('content', keywords);
  }, [title, description, keywords]);

  return null;
};
