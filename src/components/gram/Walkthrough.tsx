"use client";

import { useEffect, useRef, useState } from "react";
import { EXAMPLE_GRAM } from "./example";
import { GramBoard } from "./GramBoard";

const STEPS = [
  {
    title: "Here's an example",
    body: "This is how someone might fill in a Gram. Each Sticky is a moment. Higher means happier, lower means unhappier. The left edge is where they chose to start; the right edge is now.",
  },
  {
    title: "Add your moments",
    body: "Click any spot on the chart to add a Sticky there, or drag ＋ Sticky onto it. Type a word or a paragraph, or leave it empty. The text shrinks to fit, and Fit text makes the note bigger.",
  },
  {
    title: "The pin is the moment",
    body: "Each Sticky has a pin. Drag the pin to change when and how you felt. Drag the note itself to move it out of the way; a dotted line keeps them joined. Hide notes if they get crowded.",
  },
  {
    title: "Take your time",
    body: "Everything saves as you go, so you can stop and come back later. Press Draw my curve to join your pins. When you've finished, press I'm done. Your Researcher sees your Gram only then, and you can still reopen it.",
  },
];

export function Walkthrough({ onClose }: { onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [step, setStep] = useState(0);
  const [replay, setReplay] = useState(0);
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  const s = STEPS[step];
  return (
    <dialog ref={dialog} className="walkthrough" onClose={onClose} aria-labelledby="wt-title">
      <div className="stack">
        <p className="small muted">Step {step + 1} of {STEPS.length}</p>
        <h2 id="wt-title">{s.title}</h2>
        <p>{s.body}</p>
        {step === 0 && (
          <div className="wt-example">
            <GramBoard key={replay} {...EXAMPLE_GRAM} curveOn pinsOnly={false} intro label="Example Gram" />
          </div>
        )}
        <div className="row">
          {step === 0 && <button className="btn quiet" onClick={() => setReplay((r) => r + 1)}>Replay</button>}
          <span className="spacer" />
          {step > 0 && <button className="btn" onClick={() => setStep(step - 1)}>Back</button>}
          {step < STEPS.length - 1 ? (
            <>
              <button className="btn quiet" onClick={() => dialog.current?.close()}>Skip</button>
              <button className="btn primary" onClick={() => setStep(step + 1)}>Next</button>
            </>
          ) : (
            <button className="btn primary" onClick={() => dialog.current?.close()}>Start my Gram</button>
          )}
        </div>
      </div>
    </dialog>
  );
}
