(ns emogram.gram.copy
  "Words the app shows. Kept together so they're easy to review with a lawyer later."
  (:require [emogram.gram.retention :as retention]))

(def default-primer
  "Think about your experience, from a starting point you choose up to today. Add a Sticky for each moment that stood out, and place it as high or as low as it made you feel.")

(defn interviewee-consent
  "What the Interviewee agrees to when they join (decision: consent, notices and who sees what).
  `deleted-on` is the date the Project is deleted automatically."
  [project-name researcher-name deleted-on]
  [(str "Emogram is part of \"" project-name "\", run by " researcher-name ". The consent you gave for that Project covers Emogram.")
   (str researcher-name " can see your Gram and your Stickies, with your name, once you press \"I'm done\".")
   (str "Everything in this Project, including your Gram, is deleted automatically on " deleted-on
        ". So is your Emogram account, unless you're in another Project. " researcher-name
        " can restart that " retention/days "-day countdown, and you'll always see the current date on your Gram.")
   "You can also delete your Gram and leave the Project yourself at any time."
   "If the Researcher has already exported your Gram (for example into a report), deleting it here can't recall those copies."])

(def project-retention-note
  "Shown when creating a Project."
  (str "Everything in a Project is deleted automatically " retention/days " days after you create it. You'll see the countdown on the Project, and can reset it to "
       retention/days " days at any time."))

(def researcher-consent-confirmation
  "What the Researcher confirms when creating a Project."
  "I confirm that everyone I invite has consented to this Project, and that this consent covers using Emogram. I'll tell them that exports I make can't be recalled.")
