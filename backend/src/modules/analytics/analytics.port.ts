import { Injectable } from '@nestjs/common';
@Injectable() export class AnalyticsClock { now():Date{return new Date();} }
