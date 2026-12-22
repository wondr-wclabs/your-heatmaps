"use client";

import React from "react";
import { DwellSummary } from "@/ui/components/DwellSummary";
import { MapControl } from "@/ui/components/MapControl";
import { TimeRangeControl } from "@/ui/components/TimeRangeControl";

function HeatmarkDotAtlas() {
  return (
    <div className="flex h-full w-full flex-col items-start overflow-hidden bg-default-background relative">
      <div className="flex min-h-[853px] w-full grow shrink-0 basis-0 flex-col items-start overflow-hidden bg-dark-bg relative">
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(37_41_50)_0.6px,transparent_1px)] bg-[length:9px_9px] opacity-60" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(74_83_99)_1px,transparent_1.4px)] bg-[length:5px_5px] [clip-path:polygon(6%_0%,58%_0%,57%_8%,52%_16%,47%_23%,42%_29%,36%_32%,30%_33%,24%_31%,18%_27%,13%_20%,9%_12%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(74_83_99)_1px,transparent_1.4px)] bg-[length:5px_5px] [clip-path:polygon(15%_37%,27%_36.5%,38%_36%,45%_38%,48%_43%,49%_50%,52%_58%,56%_66%,61%_75%,66%_86%,72%_100%,0%_100%,0%_74%,5%_62%,9%_52%,12%_44%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(74_83_99)_1px,transparent_1.4px)] bg-[length:5px_5px] [clip-path:polygon(70%_0%,100%_0%,100%_100%,90%_100%,85%_86%,80%_74%,74%_64%,69%_54%,66%_45%,67%_36%,70%_27%,69%_18%,67%_9%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(100_116_139)_1px,transparent_1.5px)] bg-[length:4px_4px] opacity-70 [clip-path:polygon(16%_38%,38%_37%,45%_39%,47%_45%,44%_52%,34%_55%,22%_54%,13%_50%,12%_44%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(100_116_139)_1px,transparent_1.5px)] bg-[length:4px_4px] opacity-70 [clip-path:polygon(70%_33%,86%_31%,92%_38%,90%_48%,80%_52%,72%_50%,68%_43%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(74_83_99)_1px,transparent_1.4px)] bg-[length:5px_5px] [clip-path:polygon(55%_35.4%,58%_34.8%,59%_36.2%,56.5%_37%)]" />
        <div className="flex items-start absolute inset-0 bg-[radial-gradient(circle,rgb(74_83_99)_1px,transparent_1.4px)] bg-[length:5px_5px] [clip-path:polygon(40%_31%,47%_29%,49%_31%,45%_33%,41%_33%)]" />
        <div className="flex h-px w-[86px] flex-none items-start bg-neutral-400 opacity-50 absolute left-[178px] top-[316px] -rotate-[8deg]" />
        <div className="flex h-[22px] w-px flex-none items-start bg-neutral-400 opacity-50 absolute left-[106px] top-[285px]" />
        <div className="flex h-px w-[150px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[50px] top-[380px] rotate-[22deg]" />
        <div className="flex h-px w-[180px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[60px] top-[520px] rotate-[62deg]" />
        <div className="flex h-px w-[120px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[20px] top-[440px] -rotate-[4deg]" />
        <div className="flex h-px w-[200px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[250px] top-[440px] rotate-[64deg]" />
        <div className="flex h-px w-[110px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[272px] top-[300px] rotate-[78deg]" />
        <div className="flex h-px w-[140px] flex-none items-start bg-neutral-500 opacity-25 absolute left-[40px] top-[150px] rotate-[48deg]" />
        <span className="text-label-small font-label-small text-text-muted uppercase tracking-[0.4em] opacity-60 absolute left-[-36px] top-[620px] -rotate-90">
          Pacific Ocean
        </span>
        <span className="text-label-small font-label-small text-text-muted uppercase tracking-[0.3em] opacity-70 absolute left-[178px] top-[470px] rotate-[60deg]">
          SF Bay
        </span>
        <span className="text-label-small font-label-small text-text-dim uppercase tracking-widest absolute left-[64px] top-[372px]">
          San Francisco
        </span>
        <span className="text-label-small font-label-small text-text-dim uppercase tracking-widest absolute left-[282px] top-[352px]">
          Oakland
        </span>
        <span className="text-label-small font-label-small text-text-muted uppercase tracking-widest absolute left-[118px] top-[226px]">
          Sausalito
        </span>
        <span className="text-label-small font-label-small text-text-muted uppercase tracking-widest absolute left-[300px] top-[236px]">
          Berkeley
        </span>
        <span className="text-label-small font-label-small text-text-muted uppercase tracking-widest opacity-70 absolute left-[60px] top-[296px]">
          Golden Gate
        </span>
        <div className="flex flex-col items-center gap-2 absolute left-[132px] top-[402px]">
          <div className="flex h-16 w-16 flex-none items-center justify-center rounded-full border border-dashed border-dark-border-light bg-[#94a3b80f]">
            <div className="flex h-3 w-3 flex-none items-start rounded-full border-2 border-solid border-text-dim bg-dark-bg" />
          </div>
          <div className="flex items-center gap-1.5 rounded-full border border-solid border-dark-border bg-[#111318cc] px-2.5 py-1 backdrop-blur">
            <div className="flex h-1.5 w-1.5 flex-none items-start rounded-full bg-text-muted" />
            <span className="whitespace-nowrap text-label-small font-label-small text-text-dim">
              Waiting for GPS fix
            </span>
          </div>
        </div>
        <div className="flex w-full flex-col items-start pb-10 absolute left-0 top-0 bg-gradient-to-b from-dark-bg via-[rgb(9_9_11_/_0.75)] to-transparent">
          <div className="flex w-full items-center justify-between px-6 pt-3 pb-2">
            <span className="text-caption-bold font-caption-bold text-text-primary tabular-nums">
              9:41
            </span>
            <div className="flex items-center gap-1.5">
              <div className="flex h-2.5 w-3.5 flex-none items-end gap-px">
                <div className="flex h-1 w-0.5 flex-none items-start bg-text-primary" />
                <div className="flex h-1.5 w-0.5 flex-none items-start bg-text-primary" />
                <div className="flex h-2 w-0.5 flex-none items-start bg-text-primary" />
                <div className="flex h-2.5 w-0.5 flex-none items-start bg-text-muted" />
              </div>
              <div className="flex h-2.5 w-5 flex-none items-center rounded-sm border border-solid border-text-dim px-px py-px">
                <div className="flex w-3 flex-none items-start self-stretch rounded-[1px] bg-text-primary" />
              </div>
            </div>
          </div>
          <div className="flex w-full items-start justify-between px-4 pt-2">
            <div className="flex flex-col items-start gap-0.5">
              <span className="text-heading-3 font-heading-3 text-text-primary uppercase tracking-[0.32em]">
                Heatmark
              </span>
              <span className="text-label-small font-label-small text-text-muted">
                Your time, mapped.
              </span>
            </div>
            <div className="flex h-12 w-12 flex-none items-center justify-center rounded-controls border border-border-subtle bg-surface-raised">
              <svg
                className="text-heading-2 font-heading-2 text-text-primary"
                width="1em"
                height="1em"
                viewBox="0 0 24 24"
              >
                <ellipse
                  cx="12"
                  cy="12"
                  rx="8"
                  ry="8"
                  fill="none"
                  stroke="rgb(238 240 244)"
                  strokeWidth="1.6"
                  strokeLinecap="butt"
                  strokeLinejoin="miter"
                />
                <ellipse
                  cx="12"
                  cy="12"
                  rx="3"
                  ry="3"
                  fill="none"
                  stroke="rgb(238 240 244)"
                  strokeWidth="1.6"
                  strokeLinecap="butt"
                  strokeLinejoin="miter"
                />
                <path
                  d="M12 1v3m0 16v3M1 12h3m16 0h3"
                  fill="none"
                  stroke="rgb(238 240 244)"
                  strokeWidth="1.6"
                  strokeLinecap="butt"
                  strokeLinejoin="miter"
                />
              </svg>
            </div>
          </div>
          <div className="flex w-full items-start px-4 pt-4">
            <TimeRangeControl
              className="bg-[rgb(17_19_24_/_0.8)] backdrop-blur"
              selected="today"
            />
          </div>
        </div>
        <div className="flex flex-col items-end gap-2 absolute right-4 top-[248px]">
          <div className="flex h-12 w-12 flex-none items-center justify-center rounded-controls border border-border-subtle bg-surface-raised">
            <svg
              className="text-heading-2 font-heading-2 text-text-primary"
              width="1em"
              height="1em"
              viewBox="0 0 24 24"
            >
              <path
                d="m12 3 6 17-6-4-6 4z"
                fill="none"
                stroke="rgb(238 240 244)"
                strokeWidth="1.6"
                strokeLinecap="butt"
                strokeLinejoin="miter"
              />
            </svg>
          </div>
          <div className="flex h-12 w-12 flex-none items-center justify-center rounded-controls border border-border-subtle bg-surface-raised">
            <svg
              className="text-heading-2 font-heading-2 text-text-primary"
              width="1em"
              height="1em"
              viewBox="0 0 24 24"
            >
              <path
                d="M12 3 2 9l10 6 10-6zM2 13l10 6 10-6M2 17l10 6 10-6"
                fill="none"
                stroke="rgb(238 240 244)"
                strokeWidth="1.6"
                strokeLinecap="butt"
                strokeLinejoin="miter"
              />
            </svg>
          </div>
          <MapControl
            className="h-10 w-10 flex-none bg-[rgb(25_28_34_/_0.72)] backdrop-blur"
            ariaLabel="Locate me"
            onClick={(event: React.MouseEvent<HTMLButtonElement>) => {}}
          />
          <div className="flex flex-col items-start overflow-hidden rounded-control border border-solid border-dark-border-light bg-[#191c22b8] backdrop-blur">
            <div className="flex h-12 w-12 flex-none items-center justify-center rounded-controls border border-border-subtle bg-surface-raised">
              <svg
                className="text-heading-2 font-heading-2 text-text-primary"
                width="1em"
                height="1em"
                viewBox="0 0 24 24"
              >
                <path
                  d="M12 5v14m-7-7h14"
                  fill="none"
                  stroke="rgb(238 240 244)"
                  strokeWidth="1.6"
                  strokeLinecap="butt"
                  strokeLinejoin="miter"
                />
              </svg>
            </div>
            <div className="flex h-px w-full flex-none items-start bg-dark-border-light" />
            <div className="flex h-12 w-12 flex-none items-center justify-center rounded-controls border border-border-subtle bg-surface-raised">
              <svg
                className="text-heading-2 font-heading-2 text-text-primary"
                width="1em"
                height="1em"
                viewBox="0 0 24 24"
              >
                <path
                  d="M5 12h14"
                  fill="none"
                  stroke="rgb(238 240 244)"
                  strokeWidth="1.6"
                  strokeLinecap="butt"
                  strokeLinejoin="miter"
                />
              </svg>
            </div>
          </div>
        </div>
        <div className="flex w-full flex-col items-start gap-3 px-3 pt-12 absolute left-0 bottom-0 bg-gradient-to-t from-dark-bg via-[rgb(9_9_11_/_0.85)] to-transparent">
          <div className="flex w-full items-end justify-between px-1 gap-3">
            <span className="text-label-small font-label-small text-text-muted opacity-80">
              © OpenStreetMap contributors
            </span>
            <div className="flex items-center gap-2 rounded-full border border-solid border-dark-border bg-[#111318cc] px-3 py-1.5 backdrop-blur">
              <span className="text-label-small font-label-small text-text-muted">
                Less time
              </span>
              <div className="flex items-center gap-1.5">
                <div className="flex h-1.5 w-1.5 flex-none items-start rounded-full bg-heat-spectrum-low" />
                <div className="flex h-2 w-2 flex-none items-start rounded-full bg-heat-spectrum-blue" />
                <div className="flex h-2.5 w-2.5 flex-none items-start rounded-full bg-heat-spectrum-violet" />
                <div className="flex h-3 w-3 flex-none items-start rounded-full bg-heat-spectrum-amber" />
                <div className="flex h-3.5 w-3.5 flex-none items-start rounded-full bg-heat-spectrum-high shadow-[0px_0px_8px_0px_#f4ed628c]" />
              </div>
              <span className="text-label-small font-label-small text-heat-spectrum-high">
                More time
              </span>
            </div>
          </div>
          <DwellSummary
            duration="0m"
            location="No location yet"
            isTracking={false}
          />
          <div className="flex w-full items-center justify-center px-6">
            <span className="text-caption font-caption text-subtext-color text-center">
              Your map starts here. Start tracking to leave your first mark.
            </span>
          </div>
          <div className="flex w-full items-center justify-center py-2">
            <div className="flex h-1 w-28 flex-none items-start rounded-full bg-text-dim opacity-70" />
          </div>
        </div>
      </div>
    </div>
  );
}

export default HeatmarkDotAtlas;
