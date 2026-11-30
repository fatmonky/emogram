(ns emogram.gram.copy
  "Words the app shows. Kept together so they're easy to review with a lawyer later.")

(def default-primer
  "Think about your experience, from a starting point you choose up to today. Add a Sticky for each moment that stood out, and place it as high or as low as it made you feel.")

(defn interviewee-consent
  "What the Interviewee agrees to when they join (decision: consent, notices and who sees what)."
  [project-name researcher-name]
  [(str "Emogram is part of \"" project-name "\", run by " researcher-name ". The consent you gave for that Project covers Emogram.")
   (str researcher-name " can see your Gram and your Stickies, with your name, once you press \"I'm done\".")
   "You can delete your Gram and leave the Project at any time. Your Gram is kept until you or the Researcher delete it."
   "If the Researcher has already exported your Gram (for example into a report), deleting it here can't recall those copies."])

(def researcher-consent-confirmation
  "What the Researcher confirms when creating a Project."
  "I confirm that everyone I invite has consented to this Project, and that this consent covers using Emogram. I'll tell them that exports I make can't be recalled.")
